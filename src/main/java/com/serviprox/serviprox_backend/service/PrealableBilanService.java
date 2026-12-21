package com.serviprox.serviprox_backend.service;

import com.serviprox.serviprox_backend.dto.PrealableBilanDTO;
import com.serviprox.serviprox_backend.entity.Acteur;
import com.serviprox.serviprox_backend.entity.Affectation;
import com.serviprox.serviprox_backend.entity.Commande;
import com.serviprox.serviprox_backend.entity.ConfigPrestataire;
import com.serviprox.serviprox_backend.entity.ConfigurationService;
import com.serviprox.serviprox_backend.enums.StatutCommande;
import com.serviprox.serviprox_backend.repository.AffectationRepository;
import com.serviprox.serviprox_backend.repository.CommandeRepository;
import com.serviprox.serviprox_backend.repository.ConfigPrestataireRepository;
import com.serviprox.serviprox_backend.service.MissionConfig.TypeMission;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

/**
 * COUCHE 1 — relie la règle « une mission avant le bilan » (PrealableBilan) à la base de données.
 *
 * Ne modifie NI la commande, NI ses affectations : il lit la configuration du service du prestataire
 * (missionsAgent), le mode de dépôt de la commande et l'état de la mission confiée à un agent.
 * Quand l'agent n'a pas encore répondu, il donne aussi son téléphone et le temps écoulé
 * (voir DelaiReponse) pour que le prestataire puisse l'appeler ou confier la mission à un autre.
 */
@Service
@RequiredArgsConstructor
public class PrealableBilanService {

    private static final Logger log = LoggerFactory.getLogger(PrealableBilanService.class);

    private final CommandeRepository commandeRepository;
    private final AffectationRepository affectationRepository;
    private final ConfigPrestataireRepository configPrestataireRepository;
    private final RetraitMission retraitMission;

    /** Pour l'écran du prestataire de la commande (ou un administrateur). */
    @Transactional(readOnly = true)
    public PrealableBilanDTO etat(Long commandeId, MissionAgent.Acces acces) {
        Commande commande = commandeRepository.findById(commandeId)
                .orElseThrow(() -> new MissionAgent.Introuvable("Commande introuvable"));
        boolean prestataireDeLaCommande = commande.getPrestataire() != null
                && acces.prestataire() && acces.estUtilisateur(commande.getPrestataire().getId());
        if (!acces.admin() && !prestataireDeLaCommande) {
            throw new MissionAgent.AccesRefuse("Réservé au prestataire de cette commande");
        }
        return evaluer(commande);
    }

    /**
     * Le message à montrer si le bilan doit attendre ; null si la voie est libre.
     * Ne regarde que les commandes qui attendent leur bilan (statut CREE) : pour toutes les autres,
     * la réponse est immédiate. Une erreur imprévue ne bloque jamais le prestataire, mais elle est journalisée en ERREUR
     * avec sa trace ; et quand la configuration n'exige rien pour la commande, le journal le dit (mode de dépôt compris).
     */
    @Transactional(readOnly = true)
    public String obstacleAvantBilan(Long commandeId) {
        try {
            Commande commande = commandeRepository.findById(commandeId).orElse(null);
            if (commande == null || commande.getStatutCommande() != StatutCommande.CREE) {
                return null;
            }
            PrealableBilanDTO etat = evaluer(commande);
            if (!Boolean.TRUE.equals(etat.getRequis())) {
                // Le cas qui passe inaperçu à l'écran : la configuration n'exige rien pour ce mode de dépôt.
                log.info("Mission avant le bilan : commande {} (mode de dépôt « {} ») : la configuration de son prestataire "
                        + "n'exige aucune mission avant le bilan", commandeId, commande.getModeDepot());
            }
            return Boolean.TRUE.equals(etat.getBloque()) ? etat.getMessage() : null;
        } catch (RuntimeException e) {
            // Le prestataire n'est pas bloqué par une panne du contrôle, mais la panne doit se voir dans le journal.
            log.error("Mission avant le bilan : contrôle IGNORÉ pour la commande {} : elle n'est PAS protégée", commandeId, e);
            return null;
        }
    }

    private PrealableBilanDTO evaluer(Commande commande) {
        MissionConfig config = MissionConfig.depuisJson(missionsAgentDe(commande));
        TypeMission requis = PrealableBilan.typeRequis(config, commande.getModeDepot()).orElse(null);

        String statutMission = null;
        String nomAgent = null;
        String telephoneAgent = null;
        Integer depuisMinutes = null;
        Integer delaiMinutes = null;
        Boolean reassignable = null;
        if (requis != null) {
            Optional<Affectation> mission = affectationRepository.findByCommandeId(commande.getId()).stream()
                    .filter(a -> requis.code().equalsIgnoreCase(a.getTypeAffectation()))
                    .findFirst();
            if (mission.isPresent()) {
                Affectation affectation = mission.get();
                String s = affectation.getStatut();
                statutMission = (s == null || s.isBlank()) ? MissionProgression.EN_ATTENTE : s;
                nomAgent = nomComplet(affectation.getAgent());
                telephoneAgent = telephoneDe(affectation.getAgent());
                DelaiReponse.Verdict verdict = retraitMission.verdict(affectation);
                if (verdict.enAttente()) {
                    depuisMinutes = verdict.minutesEcoulees() >= 0
                            ? (int) Math.min(verdict.minutesEcoulees(), 1_000_000L) : null;
                    delaiMinutes = retraitMission.delaiMinutes();
                    reassignable = verdict.retirable();
                }
            }
        }

        boolean creee = commande.getStatutCommande() == StatutCommande.CREE;
        PrealableBilan.Etat etat = PrealableBilan.evaluer(requis, statutMission, nomAgent, creee);

        PrealableBilanDTO dto = new PrealableBilanDTO();
        dto.setRequis(etat.requis());
        dto.setCode(etat.code());
        dto.setLibelle(etat.libelle());
        dto.setStatut(etat.statut());
        dto.setNomAgent(etat.nomAgent());
        dto.setBloque(etat.bloque());
        dto.setMessage(etat.message());
        dto.setTelephoneAgent(telephoneAgent);
        dto.setDepuisMinutes(depuisMinutes);
        dto.setDelaiMinutes(delaiMinutes);
        dto.setReassignable(reassignable);
        return dto;
    }

    /** La configuration des missions du service du prestataire ; null si le prestataire n'est pas configuré. */
    private String missionsAgentDe(Commande commande) {
        if (commande.getPrestataire() == null || commande.getPrestataire().getId() == null) {
            return null;
        }
        return configPrestataireRepository.findByPrestataireId(commande.getPrestataire().getId())
                .map(ConfigPrestataire::getConfigurationService)
                .map(ConfigurationService::getMissionsAgent)
                .orElse(null);
    }

    private static String nomComplet(Acteur a) {
        if (a == null) {
            return "";
        }
        String prenom = a.getPrenom() != null ? a.getPrenom().trim() : "";
        String nom = a.getNom() != null ? a.getNom().trim() : "";
        return (prenom + " " + nom).trim();
    }

    private static String telephoneDe(Acteur a) {
        if (a == null || a.getTelephone() == null || a.getTelephone().isBlank()) {
            return null;
        }
        return a.getTelephone().trim();
    }
}