package com.serviprox.serviprox_backend.service;

import com.serviprox.serviprox_backend.entity.Acteur;
import com.serviprox.serviprox_backend.entity.Affectation;
import com.serviprox.serviprox_backend.entity.Agent;
import com.serviprox.serviprox_backend.entity.Commande;
import com.serviprox.serviprox_backend.repository.AffectationRepository;
import com.serviprox.serviprox_backend.repository.AgentRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.LocalDateTime;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * COUCHE 1 — retirer une mission à l'agent qui n'a pas répondu, pour pouvoir la confier à un autre.
 *
 * Appelé par MissionAgent.assigner AVANT son contrôle « une mission de ce type est déjà confiée ».
 * Rien n'est retiré si la règle (DelaiReponse) ne le permet pas, et rien n'est retiré à demi :
 * tout se passe dans la transaction de l'assignation, donc si la nouvelle assignation échoue,
 * l'ancien agent garde sa mission.
 *
 * Quand une mission est retirée :
 *   • l'ancienne affectation est supprimée (comme pour une mission refusée) ;
 *   • l'ancien agent redevient disponible s'il n'a plus aucune autre mission en attente ou en cours ;
 *   • il est prévenu (notification dans l'application + notification push, envoyée après validation) ;
 *   • le journal de la commande garde la trace : qui, quand, depuis combien de minutes.
 *
 * Réglage : serviprox.mission.delai-reponse-min (minutes, 5 par défaut ; 0 = aucune attente).
 */
@Service
public class RetraitMission {

    private static final Logger log = LoggerFactory.getLogger(RetraitMission.class);

    private static final Set<String> STATUTS_ACTIFS = Set.of(
            MissionProgression.EN_ATTENTE, MissionProgression.CONFIRMEE, MissionProgression.EN_COURS);

    private final AffectationRepository affectationRepository;
    private final AgentRepository agentRepository;
    private final NotificationService notificationService;
    private final FcmService fcmService;
    private final EvenementSuiviService evenementSuiviService;
    private final int delaiMinutes;

    public RetraitMission(AffectationRepository affectationRepository,
                          AgentRepository agentRepository,
                          NotificationService notificationService,
                          FcmService fcmService,
                          EvenementSuiviService evenementSuiviService,
                          @Value("${serviprox.mission.delai-reponse-min:5}") int delaiMinutes) {
        this.affectationRepository = affectationRepository;
        this.agentRepository = agentRepository;
        this.notificationService = notificationService;
        this.fcmService = fcmService;
        this.evenementSuiviService = evenementSuiviService;
        this.delaiMinutes = DelaiReponse.delaiValide(delaiMinutes);
    }

    /** L'attente appliquée, en minutes. */
    public int delaiMinutes() {
        return delaiMinutes;
    }

    /** Où en est l'attente de la réponse de l'agent pour cette affectation (pour l'écran du prestataire). */
    public DelaiReponse.Verdict verdict(Affectation affectation) {
        return DelaiReponse.evaluer(affectation.getStatut(), affectation.getDateAffectation(),
                LocalDateTime.now(), delaiMinutes);
    }

    /**
     * Si la mission « codeMission » de la commande est encore sans réponse de son agent ET que l'attente est écoulée,
     * la lui retire et renvoie true. Renvoie false quand il n'y a rien à retirer (aucune mission de ce type, ou
     * l'agent a déjà répondu : l'ancien contrôle « déjà confiée » s'applique alors).
     *
     * @throws IllegalArgumentException (message prêt à afficher) si la mission est encore sans réponse mais ne peut pas
     *                                  être retirée : attente non écoulée, même agent redemandé, nouvel agent indisponible.
     */
    @Transactional
    public boolean retirerSiSansReponse(Long commandeId, String codeMission, Agent nouvelAgent, Long acteurId) {
        Optional<Affectation> existante =
                affectationRepository.findByCommandeIdAndTypeAffectation(commandeId, codeMission);
        if (existante.isEmpty()) {
            return false;
        }
        Affectation ancienne = existante.get();
        DelaiReponse.Verdict verdict = verdict(ancienne);
        if (!verdict.enAttente()) {
            return false;
        }

        Agent ancienAgent = ancienne.getAgent();
        String nomAncien = nomComplet(ancienAgent);
        if (nouvelAgent != null && ancienAgent != null
                && Objects.equals(ancienAgent.getId(), nouvelAgent.getId())) {
            throw new IllegalArgumentException(DelaiReponse.messageMemeAgent(nomAncien));
        }
        // On ne retire rien à l'ancien agent si le nouveau ne peut pas la recevoir
        if (nouvelAgent != null && Boolean.FALSE.equals(nouvelAgent.getDisponibilite())) {
            throw new IllegalArgumentException(nomComplet(nouvelAgent) + " n'est pas disponible pour le moment");
        }
        if (!verdict.retirable()) {
            throw new IllegalArgumentException(DelaiReponse.messageTropTot(nomAncien, verdict));
        }

        Commande commande = ancienne.getCommande();
        Long ancienneId = ancienne.getId();
        affectationRepository.delete(ancienne);
        affectationRepository.flush();
        libererSiPlusRienAFaire(ancienAgent, ancienneId);

        String libelle = DelaiReponse.libelleDepuisCode(codeMission);
        String sansReponse = verdict.minutesEcoulees() >= 0
                ? " (sans réponse depuis " + verdict.minutesEcoulees() + " min)" : "";

        // L'ancien agent est prévenu : sinon sa mission disparaîtrait de son écran sans explication
        if (ancienAgent != null && ancienAgent.getId() != null) {
            String message = "La mission « " + libelle + " » de la commande #" + commandeId
                    + " a été confiée à un autre agent, faute de réponse. Vous n'avez rien à faire.";
            notificationService.envoyer(ancienAgent.getId(), "MISSION_RETIREE", message);
            pousserApresValidation(ancienAgent.getId(), "Mission retirée", message, "MISSION_RETIREE");
        }

        String statutCommande = (commande != null && commande.getStatutCommande() != null)
                ? commande.getStatutCommande().name() : null;
        String suite = nouvelAgent != null ? ", puis confiée à " + nomComplet(nouvelAgent) : "";
        evenementSuiviService.enregistrer(commandeId, statutCommande, statutCommande, "MISSION_RETIREE",
                "Mission « " + libelle + " » retirée à " + (nomAncien.isEmpty() ? "l'agent" : nomAncien)
                        + sansReponse + suite, acteurId);
        log.info("Mission {} de la commande {} retirée à l'agent {}{}", codeMission, commandeId,
                ancienAgent != null ? ancienAgent.getId() : null, sansReponse);
        return true;
    }

    /** Remet l'agent « disponible » s'il n'a plus aucune autre mission en attente ou en cours. */
    private void libererSiPlusRienAFaire(Agent agent, Long affectationAIgnorer) {
        if (agent == null || agent.getId() == null) {
            return;
        }
        boolean autreActive = affectationRepository.findByAgentId(agent.getId()).stream()
                .anyMatch(x -> !Objects.equals(x.getId(), affectationAIgnorer)
                        && STATUTS_ACTIFS.contains(statutDe(x)));
        if (!autreActive) {
            agent.setDisponibilite(true);
            agentRepository.save(agent);
        }
    }

    /**
     * Notification push, envoyée APRÈS la validation de la transaction : si l'assignation échoue ensuite, l'ancien agent
     * ne reçoit pas un message qui serait faux. Un échec du push n'annule jamais l'action.
     */
    private void pousserApresValidation(Long destinataireId, String titre, String message, String type) {
        Runnable envoi = () -> {
            try {
                fcmService.envoyerNotification(destinataireId, titre, message, type);
            } catch (RuntimeException e) {
                log.warn("Notification push ignorée : {}", e.toString());
            }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    envoi.run();
                }
            });
        } else {
            envoi.run();
        }
    }

    private static String statutDe(Affectation a) {
        String s = a.getStatut();
        return (s == null || s.isBlank()) ? MissionProgression.EN_ATTENTE : s.trim().toUpperCase(java.util.Locale.ROOT);
    }

    private static String nomComplet(Acteur a) {
        if (a == null) {
            return "";
        }
        String prenom = a.getPrenom() != null ? a.getPrenom().trim() : "";
        String nom = a.getNom() != null ? a.getNom().trim() : "";
        return (prenom + " " + nom).trim();
    }
}