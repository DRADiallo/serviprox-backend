package com.serviprox.serviprox_backend.service;

import com.serviprox.serviprox_backend.dto.LivraisonClientDTO;
import com.serviprox.serviprox_backend.entity.Acteur;
import com.serviprox.serviprox_backend.entity.Affectation;
import com.serviprox.serviprox_backend.entity.Commande;
import com.serviprox.serviprox_backend.entity.ConfigPrestataire;
import com.serviprox.serviprox_backend.entity.ConfigurationService;
import com.serviprox.serviprox_backend.enums.StatutCommande;
import com.serviprox.serviprox_backend.enums.StatutPaiement;
import com.serviprox.serviprox_backend.repository.AffectationRepository;
import com.serviprox.serviprox_backend.repository.CommandeRepository;
import com.serviprox.serviprox_backend.repository.ConfigPrestataireRepository;
import com.serviprox.serviprox_backend.repository.PaiementRepository;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * COUCHE 1 — relie la règle « le client choisit la livraison avant de payer » (LivraisonClient) à la base.
 *
 * Ce service :
 *   • dit où en est la livraison (etat) — pour le client comme pour le prestataire ;
 *   • enregistre le frais de livraison proposé par le prestataire (fixerFrais), au moment de demander le paiement ;
 *   • enregistre le choix du client (choisir) : livraison à domicile, ou retrait ;
 *   • refuse un paiement en ligne tant que le client n'a pas choisi (exigerChoixAvantPaiement) ;
 *   • décide de la suite d'un paiement encaissé (appliquerSuiteApresPaiement) : étape de livraison, ou clôture ;
 *   • enregistre la confirmation du client : il a reçu et vérifié sa commande (confirmerReception) ;
 *   • laisse le prestataire clôturer la commande, son paiement reçu ET la réception confirmée par le client
 *     (cloturerParLePrestataire).
 *
 * Il ne dépend NI de CommandeService NI de PaiementService (c'est PaiementService qui l'appelle).
 * La mission de l'agent reste gérée par MissionAgent : ici on la LIT seulement.
 */
@Service
@RequiredArgsConstructor
public class LivraisonClientService {

    private static final Logger log = LoggerFactory.getLogger(LivraisonClientService.class);

    private final CommandeRepository commandeRepository;
    private final AffectationRepository affectationRepository;
    private final ConfigPrestataireRepository configPrestataireRepository;
    private final PaiementRepository paiementRepository;
    private final NotificationService notificationService;
    private final FcmService fcmService;
    private final EvenementSuiviService evenementSuiviService;

    /**
     * Le client doit choisir (livraison ou retrait) avant de payer en ligne.
     * Exception à part pour que le contrôleur de paiement réponde 400 avec le message, plutôt qu'une erreur serveur.
     */
    public static class ChoixRequis extends RuntimeException {
        public ChoixRequis(String message) {
            super(message);
        }
    }

    // ═══════════════════════════════════════════════════════════════
    // LECTURE
    // ═══════════════════════════════════════════════════════════════

    /** Pour le client de la commande, son prestataire ou un administrateur. */
    @Transactional(readOnly = true)
    public LivraisonClientDTO etat(Long commandeId, MissionAgent.Acces acces) {
        Commande commande = charger(commandeId);
        boolean leClient = estLeClient(commande, acces);
        boolean lePrestataire = acces.prestataire() && commande.getPrestataire() != null
                && acces.estUtilisateur(commande.getPrestataire().getId());
        if (!acces.admin() && !leClient && !lePrestataire) {
            throw new MissionAgent.AccesRefuse("Cette commande n'est pas la vôtre");
        }
        return evaluer(commande, leClient);
    }

    // ═══════════════════════════════════════════════════════════════
    // LE CLIENT CHOISIT
    // ═══════════════════════════════════════════════════════════════

    /** Livraison à domicile (true) ou retrait par le client (false) ; modifiable tant qu'aucun paiement n'est enregistré. */
    @Transactional
    public LivraisonClientDTO choisir(Long commandeId, boolean livraison, MissionAgent.Acces acces) {
        Commande commande = charger(commandeId);
        exigerLeClient(commande, acces);
        Contexte ctx = contexteDe(commande);
        if (!ctx.possible()) {
            throw new IllegalArgumentException("Cette commande n'a pas de livraison à domicile");
        }
        if (commande.getStatutCommande() != StatutCommande.ATTENTE_PAIEMENT) {
            throw new IllegalArgumentException("Le choix de la livraison se fait au moment du paiement");
        }
        if (paiementRepository.findByCommandeId(commandeId).isPresent()) {
            throw new IllegalArgumentException("Le paiement est déjà enregistré : le choix ne peut plus changer");
        }
        Boolean ancien = commande.getLivraisonDemandee();
        commande.setLivraisonDemandee(livraison);
        // Le frais de livraison proposé par le prestataire entre dans le total (ou en sort) selon le choix du client
        commande.setMontantTotal(FraisCommande.totalApresChoix(
                commande.getMontantTotal(), commande.getPrixCourseLivraison(), ancien, livraison));
        commandeRepository.save(commande);

        if (!Boolean.valueOf(livraison).equals(ancien)) {
            String choix = livraison ? "demande la livraison à domicile" : "récupérera sa commande lui-même";
            String detail = detailDuChoix(commande, livraison);
            tracer(commande, "CHOIX_LIVRAISON", "Le client " + choix + detail, acces.utilisateurId());
            prevenir(idPrestataire(commande), "CHOIX_LIVRAISON", "Choix du client",
                    "Commande #" + commandeId + " : le client " + choix + detail + ".");
        }
        return evaluer(commande, true);
    }

    /** « (frais de livraison : 500 FCFA, total : 5 500 FCFA) » quand un frais de livraison existe ; sinon rien. */
    private static String detailDuChoix(Commande commande, boolean livraison) {
        double frais = FraisCommande.montant(commande.getPrixCourseLivraison());
        if (!(frais > 0)) {
            return "";
        }
        String total = FraisCommande.texte(FraisCommande.montant(commande.getMontantTotal()));
        return livraison
                ? " (frais de livraison : " + FraisCommande.texte(frais) + ", total : " + total + ")"
                : " (total : " + total + ")";
    }

    // ═══════════════════════════════════════════════════════════════
    // LE PRESTATAIRE PROPOSE LE FRAIS DE LIVRAISON
    // ═══════════════════════════════════════════════════════════════

    /**
     * Le prestataire fixe le frais de livraison à domicile (0 = gratuite), au moment où il demande le paiement : le
     * client le voit avec sa question et décide selon son budget. Le frais n'entre dans le total que si le client choisit
     * la livraison (voir choisir). Modifiable tant que le client n'a pas choisi la livraison et que rien n'est payé.
     */
    @Transactional
    public LivraisonClientDTO fixerFrais(Long commandeId, Double montant, MissionAgent.Acces acces) {
        Commande commande = charger(commandeId);
        exigerLePrestataire(commande, acces);
        double frais = FraisCommande.fraisValide(montant, "frais de livraison");
        if (!contexteDe(commande).possible()) {
            throw new IllegalArgumentException("Cette commande n'a pas de livraison à domicile");
        }
        StatutCommande statut = commande.getStatutCommande();
        if (statut == StatutCommande.CLOTUREE || statut == StatutCommande.ANNULEE) {
            throw new IllegalArgumentException("La commande est terminée : le frais de livraison ne peut plus changer");
        }
        if (paiementRepository.findByCommandeId(commandeId).isPresent()) {
            throw new IllegalArgumentException(
                    "Le paiement est déjà enregistré : le frais de livraison ne peut plus changer");
        }
        if (Boolean.TRUE.equals(commande.getLivraisonDemandee())) {
            throw new IllegalArgumentException(
                    "Le client a déjà choisi la livraison : le frais de livraison ne peut plus changer");
        }
        double ancien = FraisCommande.montant(commande.getPrixCourseLivraison());
        commande.setPrixCourseLivraison(frais);
        commandeRepository.save(commande);

        if (frais != ancien) {
            tracer(commande, "FRAIS_LIVRAISON",
                    frais > 0
                            ? "Frais de livraison à domicile proposé : " + FraisCommande.texte(frais)
                            : "Livraison à domicile gratuite",
                    acces.utilisateurId());
        }
        return evaluer(commande, false);
    }

    // ═══════════════════════════════════════════════════════════════
    // LE PAIEMENT
    // ═══════════════════════════════════════════════════════════════

    /**
     * À appeler avant d'enregistrer un paiement en ligne : tant que le client n'a pas choisi entre la livraison et le
     * retrait, on refuse (ChoixRequis). Ne fait rien si la commande n'a pas ce choix ou si le client a déjà choisi.
     */
    public void exigerChoixAvantPaiement(Commande commande) {
        if (commande.getLivraisonDemandee() != null) {
            return;
        }
        if (contexteDe(commande).possible()) {
            throw new ChoixRequis("Avant de payer, choisissez : livraison à domicile ou retrait de votre commande.");
        }
    }

    /** Le client a-t-il demandé la livraison et une étape de livraison suit-elle le paiement ? */
    public boolean livraisonPrevue(Commande commande) {
        return LivraisonClient.livraisonPrevue(commande.getLivraisonDemandee(), commande.getEtapesEffectives());
    }

    /**
     * La suite d'un paiement encaissé. Modifie la commande (l'appelant l'enregistre) :
     *   • livraison demandée → EN_COURS à l'étape qui suit le paiement (la livraison) ; renvoie true ;
     *   • sinon → CLOTUREE, comme avant ; renvoie false.
     */
    public boolean appliquerSuiteApresPaiement(Commande commande) {
        String ancien = commande.getStatutCommande() != null ? commande.getStatutCommande().name() : null;
        if (livraisonPrevue(commande)) {
            String etape = LivraisonClient.etapeApresPaiement(commande.getEtapesEffectives());
            commande.setStatutCommande(StatutCommande.EN_COURS);
            commande.setEtapeCourante(etape);
            tracerChangement(commande, ancien, "EN_COURS", "PAIEMENT_LIVRAISON",
                    "Paiement reçu : la commande part en livraison à domicile (" + etape + ")", idClient(commande));
            return true;
        }
        commande.setStatutCommande(StatutCommande.CLOTUREE);
        commande.setEtapeCourante(null);
        return false;
    }

    // ═══════════════════════════════════════════════════════════════
    // LE CLIENT A REÇU SA COMMANDE
    // ═══════════════════════════════════════════════════════════════

    /**
     * « Tout est conforme » : le client confirme avoir reçu et vérifié sa commande. Seul le client de la commande peut
     * le faire. La commande n'est PAS clôturée ici : on enregistre la date de la confirmation et on prévient le
     * prestataire, qui clôture ensuite (cloturerParLePrestataire).
     */
    @Transactional
    public LivraisonClientDTO confirmerReception(Long commandeId, MissionAgent.Acces acces) {
        Commande commande = charger(commandeId);
        exigerLeClient(commande, acces);
        LivraisonClientDTO etat = evaluer(commande, true);
        if (!Boolean.TRUE.equals(etat.getEnLivraison())) {
            throw new IllegalArgumentException("Cette commande n'est pas en cours de livraison");
        }
        if (Boolean.TRUE.equals(etat.getReceptionConfirmee())) {
            throw new IllegalArgumentException("Vous avez déjà confirmé la réception de votre commande");
        }
        if (!Boolean.TRUE.equals(etat.getPeutConfirmer())) {
            throw new IllegalArgumentException("L'agent n'a pas encore indiqué avoir remis votre commande");
        }
        commande.setReceptionConfirmeeLe(LocalDateTime.now());
        commandeRepository.save(commande);

        tracer(commande, "RECEPTION_CONFIRMEE",
                "Le client confirme avoir reçu et vérifié sa commande : tout est conforme", acces.utilisateurId());
        prevenir(idPrestataire(commande), "RECEPTION_CONFIRMEE", "✅ Réception confirmée",
                "Le client a confirmé avoir bien reçu la commande #" + commandeId + ". Vous pouvez la clôturer.");
        return evaluer(commande, true);
    }

    // ═══════════════════════════════════════════════════════════════
    // LE PRESTATAIRE CLÔTURE, APRÈS LA CONFIRMATION DU CLIENT
    // ═══════════════════════════════════════════════════════════════

    /**
     * Le prestataire de la commande (ou un administrateur) clôture une commande en livraison à domicile, une fois son
     * paiement reçu ET la réception confirmée par le client (voir LivraisonClient.refusCloturePrestataire). Avant la
     * confirmation du client, la clôture est refusée, même si le paiement est reçu et même si l'agent a livré.
     * Le client est prévenu (notification + push).
     */
    @Transactional
    public LivraisonClientDTO cloturerParLePrestataire(Long commandeId, MissionAgent.Acces acces) {
        Commande commande = charger(commandeId);
        exigerLePrestataire(commande, acces);
        if (!contexteDe(commande).possible()) {
            throw new IllegalArgumentException("Cette commande n'a pas de livraison à domicile");
        }
        LivraisonClientDTO etat = evaluer(commande, false);
        String refus = refusDeCloture(commande, Boolean.TRUE.equals(etat.getEnLivraison()));
        if (refus != null) {
            throw new IllegalArgumentException(refus);
        }
        String ancien = commande.getStatutCommande().name();
        commande.setStatutCommande(StatutCommande.CLOTUREE);
        commande.setEtapeCourante(null);
        commandeRepository.save(commande);

        String qui = acces.admin() ? "L'administrateur" : "Le prestataire";
        tracerChangement(commande, ancien, "CLOTUREE", "CLOTURE_PRESTATAIRE",
                qui + " clôture la commande : réception confirmée par le client, paiement reçu",
                acces.utilisateurId());
        prevenir(idClient(commande), "COMMANDE_CLOTUREE", "✅ Commande clôturée",
                "Votre commande #" + commandeId + " est clôturée. Merci pour votre confiance !");
        return evaluer(commande, false);
    }

    /** Le paiement est-il encaissé ? En ligne : tout de suite ; en espèces : une fois confirmé par le prestataire. */
    private boolean paiementRecu(Long commandeId) {
        return paiementRepository.findByCommandeId(commandeId)
                .map(p -> p.getStatut() == StatutPaiement.EFFECTUE)
                .orElse(false);
    }

    /** Le client a-t-il confirmé avoir reçu et vérifié sa commande ? */
    private static boolean receptionConfirmee(Commande commande) {
        return commande.getReceptionConfirmeeLe() != null;
    }

    /** Pourquoi le prestataire ne peut pas clôturer cette commande maintenant ; null s'il le peut. */
    private String refusDeCloture(Commande commande, boolean enLivraison) {
        return LivraisonClient.refusCloturePrestataire(
                commande.getStatutCommande() != null ? commande.getStatutCommande().name() : null,
                enLivraison, paiementRecu(commande.getId()), receptionConfirmee(commande));
    }

    // ═══════════════════════════════════════════════════════════════
    // CE QU'ON SAIT D'UNE COMMANDE
    // ═══════════════════════════════════════════════════════════════

    private LivraisonClientDTO evaluer(Commande commande, boolean pourLeClient) {
        Contexte ctx = contexteDe(commande);
        LivraisonClientDTO dto = new LivraisonClientDTO();
        dto.setLivraisonDemandee(commande.getLivraisonDemandee());
        dto.setPossible(ctx.possible());
        if (!ctx.possible()) {
            dto.setChoixRequis(false);
            dto.setPeutChoisir(false);
            dto.setEnLivraison(false);
            dto.setPeutConfirmer(false);
            dto.setReceptionConfirmee(false);
            dto.setPeutCloturer(false);
            return dto;
        }
        LivraisonClient.Option option = ctx.option().orElseThrow();
        dto.setQuestion(option.question());
        // Le frais de livraison proposé par le prestataire (0 = livraison gratuite) : montré avec la réponse « oui »
        double fraisLivraison = FraisCommande.montant(commande.getPrixCourseLivraison());
        dto.setReponseOui(FraisCommande.libelleOui(option.reponseOui(), fraisLivraison));
        dto.setReponseNon(option.reponseNon());
        dto.setCodeMission(option.code());
        dto.setEtapeLivraison(ctx.etapeApresPaiement());

        boolean auPaiement = commande.getStatutCommande() == StatutCommande.ATTENTE_PAIEMENT;
        boolean paiementEnregistre = paiementRepository.findByCommandeId(commande.getId()).isPresent();
        boolean enLivraison = commande.getStatutCommande() == StatutCommande.EN_COURS
                && Boolean.TRUE.equals(commande.getLivraisonDemandee())
                && ctx.etapeApresPaiement().equals(commande.getEtapeCourante());

        Affectation mission = missionDe(commande.getId(), option.code());
        String statutMission = LivraisonClient.AUCUNE;
        String nomAgent = null;
        if (mission != null) {
            statutMission = statutDe(mission);
            String nom = nomComplet(mission.getAgent());
            nomAgent = nom.isEmpty() ? null : nom;
        }
        dto.setStatutMission(statutMission);
        dto.setNomAgent(nomAgent);
        dto.setChoixRequis(auPaiement && !paiementEnregistre && commande.getLivraisonDemandee() == null);
        dto.setPeutChoisir(auPaiement && !paiementEnregistre);
        dto.setEnLivraison(enLivraison);
        boolean receptionConfirmee = receptionConfirmee(commande);
        dto.setReceptionConfirmee(receptionConfirmee);
        // Le client ne confirme qu'une fois, quand l'agent a terminé
        dto.setPeutConfirmer(enLivraison && !receptionConfirmee && MissionProgression.TERMINEE.equals(statutMission));
        // Le prestataire (ou l'administrateur), jamais le client : commande payée, en livraison, réception confirmée
        dto.setPeutCloturer(!pourLeClient && refusDeCloture(commande, enLivraison) == null);
        String message = LivraisonClient.message(new LivraisonClient.Situation(
                        commande.getStatutCommande() != null ? commande.getStatutCommande().name() : null,
                        paiementEnregistre, commande.getLivraisonDemandee(), enLivraison, statutMission, nomAgent,
                        receptionConfirmee),
                pourLeClient);
        if (message != null && auPaiement && !paiementEnregistre) {
            // Au moment du choix : dire ce que la livraison coûte et ce que le client paiera
            message += FraisCommande.phraseLivraison(pourLeClient, commande.getLivraisonDemandee(), fraisLivraison,
                    FraisCommande.montant(commande.getMontantTotal()));
        }
        dto.setMessage(message);
        return dto;
    }

    /** Ce que la configuration et la commande permettent, lu une seule fois par appel. */
    private record Contexte(Optional<LivraisonClient.Option> option, String etapeApresPaiement, Boolean avecAgent) {
        boolean possible() {
            return LivraisonClient.possible(option.orElse(null), etapeApresPaiement, avecAgent);
        }
    }

    private Contexte contexteDe(Commande commande) {
        String missions = null;
        Boolean avecAgent = null;
        Long prestataireId = idPrestataire(commande);
        if (prestataireId != null) {
            Optional<ConfigPrestataire> config = configPrestataireRepository.findByPrestataireId(prestataireId);
            if (config.isPresent()) {
                ConfigurationService service = config.get().getConfigurationService();
                missions = service != null ? service.getMissionsAgent() : null;
                // Même résolution que ConfigPrestataireService : la valeur du prestataire, sinon celle du service
                avecAgent = config.get().getAvecAgent() != null
                        ? config.get().getAvecAgent()
                        : (service != null ? service.getAvecAgent() : null);
            }
        }
        return new Contexte(LivraisonClient.option(missions),
                LivraisonClient.etapeApresPaiement(commande.getEtapesEffectives()), avecAgent);
    }

    /** La mission de livraison de la commande : la dernière non refusée, sinon la refusée, sinon rien. */
    private Affectation missionDe(Long commandeId, String code) {
        List<Affectation> toutes = affectationRepository.findByCommandeId(commandeId);
        Affectation refusee = null;
        for (Affectation a : toutes) {
            if (a.getTypeAffectation() == null || !code.equalsIgnoreCase(a.getTypeAffectation())) {
                continue;
            }
            if (MissionProgression.REFUSEE.equals(statutDe(a))) {
                refusee = a;
            } else {
                return a;
            }
        }
        return refusee;
    }

    // ═══════════════════════════════════════════════════════════════
    // Petits outils
    // ═══════════════════════════════════════════════════════════════

    private Commande charger(Long commandeId) {
        return commandeRepository.findById(commandeId)
                .orElseThrow(() -> new MissionAgent.Introuvable("Commande introuvable"));
    }

    private static boolean estLeClient(Commande commande, MissionAgent.Acces acces) {
        return acces.client() && commande.getClient() != null && acces.estUtilisateur(commande.getClient().getId());
    }

    private static void exigerLeClient(Commande commande, MissionAgent.Acces acces) {
        if (!estLeClient(commande, acces)) {
            throw new MissionAgent.AccesRefuse("Réservé au client de cette commande");
        }
    }

    private static void exigerLePrestataire(Commande commande, MissionAgent.Acces acces) {
        boolean lePrestataire = acces.prestataire() && commande.getPrestataire() != null
                && acces.estUtilisateur(commande.getPrestataire().getId());
        if (!acces.admin() && !lePrestataire) {
            throw new MissionAgent.AccesRefuse("Réservé au prestataire de cette commande");
        }
    }

    private static String statutDe(Affectation a) {
        String s = a.getStatut();
        return (s == null || s.isBlank()) ? MissionProgression.EN_ATTENTE : s.trim().toUpperCase(Locale.ROOT);
    }

    private static Long idClient(Commande commande) {
        return commande.getClient() != null ? commande.getClient().getId() : null;
    }

    private static Long idPrestataire(Commande commande) {
        return commande.getPrestataire() != null ? commande.getPrestataire().getId() : null;
    }

    private static String nomComplet(Acteur a) {
        if (a == null) {
            return "";
        }
        String prenom = a.getPrenom() != null ? a.getPrenom().trim() : "";
        String nom = a.getNom() != null ? a.getNom().trim() : "";
        return (prenom + " " + nom).trim();
    }

    /** Écrit dans le journal de la commande, sans changer son statut. */
    private void tracer(Commande commande, String type, String message, Long acteurId) {
        String statut = commande.getStatutCommande() != null ? commande.getStatutCommande().name() : null;
        tracerChangement(commande, statut, statut, type, message, acteurId);
    }

    /** Écrit dans le journal ; un incident du journal n'annule jamais l'action. */
    private void tracerChangement(Commande commande, String ancien, String nouveau, String type, String message,
                                  Long acteurId) {
        try {
            evenementSuiviService.enregistrer(commande.getId(), ancien, nouveau, type, message, acteurId);
        } catch (RuntimeException e) {
            log.warn("Journal de la commande {} ignoré : {}", commande.getId(), e.toString());
        }
    }

    /** Notification dans l'application + notification push ; un échec du push n'annule jamais l'action. */
    private void prevenir(Long destinataireId, String type, String titre, String message) {
        if (destinataireId == null) {
            return;
        }
        notificationService.envoyer(destinataireId, type, message);
        try {
            fcmService.envoyerNotification(destinataireId, titre, message, type);
        } catch (RuntimeException e) {
            log.warn("Notification push ignorée : {}", e.toString());
        }
    }
}