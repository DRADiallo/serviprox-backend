package com.serviprox.serviprox_backend;

import com.serviprox.serviprox_backend.config.MissionDefauts;
import com.serviprox.serviprox_backend.dto.LivraisonClientDTO;
import com.serviprox.serviprox_backend.dto.NotificationDTO;
import com.serviprox.serviprox_backend.entity.Affectation;
import com.serviprox.serviprox_backend.entity.Agent;
import com.serviprox.serviprox_backend.entity.Client;
import com.serviprox.serviprox_backend.entity.Commande;
import com.serviprox.serviprox_backend.entity.ConfigPrestataire;
import com.serviprox.serviprox_backend.entity.ConfigurationService;
import com.serviprox.serviprox_backend.entity.EvenementSuivi;
import com.serviprox.serviprox_backend.entity.Paiement;
import com.serviprox.serviprox_backend.entity.Prestataire;
import com.serviprox.serviprox_backend.enums.StatutCommande;
import com.serviprox.serviprox_backend.enums.StatutPaiement;
import com.serviprox.serviprox_backend.repository.AffectationRepository;
import com.serviprox.serviprox_backend.repository.CommandeRepository;
import com.serviprox.serviprox_backend.repository.ConfigPrestataireRepository;
import com.serviprox.serviprox_backend.repository.PaiementRepository;
import com.serviprox.serviprox_backend.service.EvenementSuiviService;
import com.serviprox.serviprox_backend.service.FcmService;
import com.serviprox.serviprox_backend.service.LivraisonClient;
import com.serviprox.serviprox_backend.service.LivraisonClientService;
import com.serviprox.serviprox_backend.service.MissionAgent;
import com.serviprox.serviprox_backend.service.NotificationService;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Une commande en livraison à domicile se clôture en deux temps (19/12) : le client confirme avoir reçu et vérifié
 * sa commande, puis le prestataire, son paiement reçu, la clôture :
 *   • la règle pure (LivraisonClient.refusCloturePrestataire et les phrases) ;
 *   • le service (LivraisonClientService.confirmerReception, cloturerParLePrestataire et les indicateurs lus par
 *     l'application), avec la base remplacée par de petites doublures en mémoire (pas de Spring, pas de base de données).
 */
class ClotureParPrestataireTest {

    private static final long CLIENT = 7L;
    private static final long AUTRE_CLIENT = 8L;
    private static final long PRESTATAIRE = 5L;
    private static final long AUTRE_PRESTATAIRE = 6L;
    private static final long COMMANDE = 38L;

    private static final String ETAPES_PRESSING =
            "[\"CREE\",\"CONFIRMEE\",\"collecte\",\"traitement\",\"ATTENTE_PAIEMENT\",\"livraison\",\"CLOTUREE\"]";
    private static final String ETAPES_REPARATION =
            "[\"CREE\",\"CONFIRMEE\",\"diagnostic\",\"reparation\",\"restitution\",\"ATTENTE_PAIEMENT\",\"CLOTUREE\"]";

    // ── Ce qui s'est passé ──────────────────────────────────────
    private Commande commande;
    private ConfigPrestataire config;
    private Paiement paiement;                                   // null : aucun paiement enregistré
    private final List<Affectation> missions = new ArrayList<>();
    private int commandesEnregistrees = 0;
    private final List<String> notifications = new ArrayList<>();
    private final List<String> pushs = new ArrayList<>();
    private final List<String> evenements = new ArrayList<>();
    private boolean pushEnPanne = false;

    // ── Les doublures ───────────────────────────────────────────
    private final CommandeRepository commandes = (CommandeRepository) Proxy.newProxyInstance(
            CommandeRepository.class.getClassLoader(), new Class<?>[] {CommandeRepository.class},
            (proxy, m, args) -> {
                switch (m.getName()) {
                    case "findById":
                        return commande != null && Objects.equals(commande.getId(), args[0])
                                ? Optional.of(commande) : Optional.empty();
                    case "save":
                        commandesEnregistrees++;
                        return args[0];
                    default:
                        throw new UnsupportedOperationException(m.getName());
                }
            });

    private final AffectationRepository affectations = (AffectationRepository) Proxy.newProxyInstance(
            AffectationRepository.class.getClassLoader(), new Class<?>[] {AffectationRepository.class},
            (proxy, m, args) -> {
                if (m.getName().equals("findByCommandeId")) {
                    return missions.stream()
                            .filter(a -> a.getCommande() != null && Objects.equals(a.getCommande().getId(), args[0]))
                            .collect(Collectors.toList());
                }
                throw new UnsupportedOperationException(m.getName());
            });

    private final ConfigPrestataireRepository configs = (ConfigPrestataireRepository) Proxy.newProxyInstance(
            ConfigPrestataireRepository.class.getClassLoader(), new Class<?>[] {ConfigPrestataireRepository.class},
            (proxy, m, args) -> {
                if (m.getName().equals("findByPrestataireId")) {
                    return Optional.ofNullable(config);
                }
                throw new UnsupportedOperationException(m.getName());
            });

    private final PaiementRepository paiements = (PaiementRepository) Proxy.newProxyInstance(
            PaiementRepository.class.getClassLoader(), new Class<?>[] {PaiementRepository.class},
            (proxy, m, args) -> {
                if (m.getName().equals("findByCommandeId")) {
                    return Optional.ofNullable(paiement);
                }
                throw new UnsupportedOperationException(m.getName());
            });

    private final NotificationService notificationService = new NotificationService(null) {
        @Override
        public NotificationDTO envoyer(Long destinataireId, String type, String message) {
            notifications.add(destinataireId + "|" + type + "|" + message);
            return null;
        }
    };

    private final FcmService fcmService = new FcmService(null) {
        @Override
        public void envoyerNotification(Long userId, String titre, String corps, String type) {
            if (pushEnPanne) {
                throw new IllegalStateException("Firebase est en panne");
            }
            pushs.add(userId + "|" + titre + "|" + corps + "|" + type);
        }
    };

    private final EvenementSuiviService evenementService = new EvenementSuiviService(null, null) {
        @Override
        public EvenementSuivi enregistrer(Long commandeId, String ancienStatut, String nouveauStatut,
                                          String type, String message, Long acteurId) {
            evenements.add(commandeId + "|" + ancienStatut + "|" + nouveauStatut + "|" + type
                    + "|" + message + "|" + acteurId);
            return null;
        }
    };

    private LivraisonClientService service() {
        return new LivraisonClientService(commandes, affectations, configs, paiements,
                notificationService, fcmService, evenementService);
    }

    // ── Les données ─────────────────────────────────────────────

    private static MissionAgent.Acces client(long id) {
        return new MissionAgent.Acces(id, false, true, false, false);
    }

    private static MissionAgent.Acces prestataire() {
        return new MissionAgent.Acces(PRESTATAIRE, false, false, true, false);
    }

    private static MissionAgent.Acces autrePrestataire() {
        return new MissionAgent.Acces(AUTRE_PRESTATAIRE, false, false, true, false);
    }

    private static MissionAgent.Acces admin() {
        return new MissionAgent.Acces(1L, true, false, false, false);
    }

    private static MissionAgent.Acces agent() {
        return new MissionAgent.Acces(9L, false, false, false, true);
    }

    private Commande uneCommande(StatutCommande statut, String etapeCourante, Boolean demandee, String etapes) {
        Client c = new Client();
        c.setId(CLIENT);
        Prestataire p = new Prestataire();
        p.setId(PRESTATAIRE);
        Commande cmd = new Commande();
        cmd.setId(COMMANDE);
        cmd.setClient(c);
        cmd.setPrestataire(p);
        cmd.setStatutCommande(statut);
        cmd.setEtapeCourante(etapeCourante);
        cmd.setLivraisonDemandee(demandee);
        cmd.setEtapesEffectives(etapes);
        commande = cmd;
        return cmd;
    }

    private void unPressing() {
        ConfigurationService s = new ConfigurationService();
        s.setTypeService("pressing");
        s.setAvecAgent(true);
        s.setMissionsAgent(MissionDefauts.PRESSING);
        config = new ConfigPrestataire();
        config.setConfigurationService(s);
    }

    private static Paiement encaisse(StatutPaiement statut) {
        Paiement p = new Paiement();
        p.setStatut(statut);
        return p;
    }

    /** Commande payée (en ligne, ou en espèces confirmées) qui part en livraison à domicile. */
    private void enLivraisonPayee() {
        unPressing();
        uneCommande(StatutCommande.EN_COURS, "livraison", true, ETAPES_PRESSING);
        paiement = encaisse(StatutPaiement.EFFECTUE);
    }

    private void mission(String statut, String type) {
        Agent a = new Agent();
        a.setId(3L);
        a.setPrenom("Awa");
        a.setNom("Sow");
        Affectation m = new Affectation();
        m.setId(100L + missions.size());
        m.setCommande(commande);
        m.setAgent(a);
        m.setStatut(statut);
        m.setTypeAffectation(type);
        missions.add(m);
    }

    private static IllegalArgumentException refus(Runnable action) {
        return assertThrows(IllegalArgumentException.class, action::run);
    }

    /** Rien n'a été touché : la commande, le journal, les notifications. */
    private void rienNAChange(StatutCommande statut, String etape) {
        assertEquals(statut, commande.getStatutCommande());
        assertEquals(etape, commande.getEtapeCourante());
        assertEquals(0, commandesEnregistrees);
        assertTrue(evenements.isEmpty());
        assertTrue(notifications.isEmpty());
        assertTrue(pushs.isEmpty());
    }

    /** Ce qui a été enregistré, journalisé et notifié jusqu'ici ne compte plus. */
    private void remiseAZero() {
        commandesEnregistrees = 0;
        notifications.clear();
        pushs.clear();
        evenements.clear();
    }

    /** L'agent a livré, le client a confirmé la réception dans l'application ; on repart d'un journal vide. */
    private void livreEtConfirme() {
        mission("TERMINEE", "LIVRAISON");
        service().confirmerReception(COMMANDE, client(CLIENT));
        remiseAZero();
    }

    // ═════════ La règle pure : qui peut clôturer, et quand ═════════

    @Test
    void uneCommandePayeeEnLivraisonDontLeClientAConfirmeLaReceptionPeutEtreCloturee() {
        assertNull(LivraisonClient.refusCloturePrestataire("EN_COURS", true, true, true));
        assertNull(LivraisonClient.refusCloturePrestataire(" en_cours ", true, true, true), "casse et espaces ignorés");
    }

    @Test
    void tantQueLeClientNAPasConfirmeLePrestataireNeCloturePas() {
        assertEquals(LivraisonClient.MESSAGE_RECEPTION_NON_CONFIRMEE,
                LivraisonClient.refusCloturePrestataire("EN_COURS", true, true, false));
        assertTrue(LivraisonClient.MESSAGE_RECEPTION_NON_CONFIRMEE.contains("pas encore confirmé"));
    }

    @Test
    void tantQueLePaiementNEstPasRecuOnNeClotureRien() {
        assertEquals(LivraisonClient.MESSAGE_PAIEMENT_NON_RECU,
                LivraisonClient.refusCloturePrestataire("EN_COURS", true, false, true));
        assertEquals(LivraisonClient.MESSAGE_PAIEMENT_NON_RECU,
                LivraisonClient.refusCloturePrestataire("EN_COURS", true, false, false),
                "le paiement passe avant la confirmation du client");
        assertEquals(LivraisonClient.MESSAGE_PAIEMENT_NON_RECU,
                LivraisonClient.refusCloturePrestataire("ATTENTE_PAIEMENT", false, false, false));
        assertEquals(LivraisonClient.MESSAGE_PAIEMENT_NON_RECU,
                LivraisonClient.refusCloturePrestataire(" attente_paiement ", true, true, true),
                "au paiement, la commande n'est jamais clôturable");
    }

    @Test
    void uneCommandeQuiNEstPasEnLivraisonNEstPasCloturable() {
        String attendu = "Cette commande n'est pas en cours de livraison à domicile.";
        assertEquals(attendu, LivraisonClient.refusCloturePrestataire("EN_COURS", false, true, true));
        assertEquals(attendu, LivraisonClient.refusCloturePrestataire("CONFIRMEE", true, true, true));
        assertEquals(attendu, LivraisonClient.refusCloturePrestataire("CREE", true, true, true));
        assertEquals(attendu, LivraisonClient.refusCloturePrestataire(null, true, true, true));
    }

    @Test
    void uneCommandeTermineeAnnuleeOuEnLitigeNeSeClotureEncorePas() {
        assertEquals("La commande est déjà clôturée.",
                LivraisonClient.refusCloturePrestataire("CLOTUREE", true, true, true));
        assertEquals("La commande est annulée : elle ne peut pas être clôturée.",
                LivraisonClient.refusCloturePrestataire("ANNULEE", true, true, true));
        assertEquals("Un litige est ouvert sur cette commande : il se règle depuis le litige.",
                LivraisonClient.refusCloturePrestataire("LITIGE", true, true, true));
        assertEquals("La commande est déjà clôturée.",
                LivraisonClient.refusCloturePrestataire("CLOTUREE", false, false, false),
                "le statut de la commande est dit en premier");
    }

    @Test
    void lesPhrasesDisentQueLeClientConfirmePuisQueLePrestataireCloture() {
        LivraisonClient.Situation fini = new LivraisonClient.Situation("EN_COURS", true, true, true, "TERMINEE", "Awa Sow");
        String prestataire = LivraisonClient.message(fini, false);
        assertTrue(prestataire.contains("quand le client aura confirmé la réception"));
        assertFalse(prestataire.contains("vous-même"), "il ne peut pas clôturer avant le client");
        String client = LivraisonClient.message(fini, true);
        assertTrue(client.contains("confirmez la réception"));
        assertFalse(client.contains("clôtur"), "le client n'a pas à clôturer : il confirme");

        LivraisonClient.Situation confirmee =
                new LivraisonClient.Situation("EN_COURS", true, true, true, "TERMINEE", "Awa Sow", true);
        assertEquals("Vous avez confirmé la réception de votre commande. Le prestataire va la clôturer. Merci !",
                LivraisonClient.message(confirmee, true));
        assertEquals("Le client a confirmé avoir bien reçu sa commande : tout est conforme. Vous pouvez la clôturer.",
                LivraisonClient.message(confirmee, false));
    }

    @Test
    void uneCommandeDejaClotureeNAPlusDePhraseDeLivraison() {
        assertNull(LivraisonClient.message(
                new LivraisonClient.Situation("CLOTUREE", true, true, false, "TERMINEE", "Awa", true), true));
        assertNull(LivraisonClient.message(
                new LivraisonClient.Situation("CLOTUREE", true, true, false, "TERMINEE", "Awa", true), false));
    }

    @Test
    void lesRoutesGeneralesRestentFermeesEtIndiquentOuAller() {
        assertTrue(LivraisonClient.clotureReserveeAuClient(true, "CLOTUREE"),
                "avancer et statut restent fermés : une seule porte");
        assertTrue(LivraisonClient.MESSAGE_CLOTURE_RESERVEE.contains("Clôturer la commande"));
        assertTrue(LivraisonClient.MESSAGE_CLOTURE_RESERVEE.contains("confirmé la réception"));
    }

    // ═════════ Le client confirme : la commande n'est pas encore clôturée ═════════

    @Test
    void leClientConfirmeEtLaCommandeResteOuverteJusquALaClotureDuPrestataire() {
        enLivraisonPayee();
        mission("TERMINEE", "LIVRAISON");
        assertTrue(service().etat(COMMANDE, client(CLIENT)).getPeutConfirmer());

        LivraisonClientDTO apres = service().confirmerReception(COMMANDE, client(CLIENT));
        assertEquals(StatutCommande.EN_COURS, commande.getStatutCommande(), "la commande n'est pas clôturée");
        assertEquals("livraison", commande.getEtapeCourante());
        assertNotNull(commande.getReceptionConfirmeeLe());
        assertEquals(1, commandesEnregistrees);
        assertTrue(apres.getEnLivraison());
        assertTrue(apres.getReceptionConfirmee());
        assertFalse(apres.getPeutConfirmer());
        assertFalse(apres.getPeutCloturer(), "le client ne clôture pas");
        assertEquals("Vous avez confirmé la réception de votre commande. Le prestataire va la clôturer. Merci !",
                apres.getMessage());
        assertEquals(1, evenements.size());
        assertTrue(evenements.get(0).startsWith(COMMANDE + "|EN_COURS|EN_COURS|RECEPTION_CONFIRMEE|"), evenements.get(0));
    }

    @Test
    void leClientConfirmeEtLePrestataireEstPrevenuQuIlPeutCloturer() {
        enLivraisonPayee();
        mission("TERMINEE", "LIVRAISON");
        service().confirmerReception(COMMANDE, client(CLIENT));
        assertEquals(1, notifications.size());
        assertEquals(PRESTATAIRE + "|RECEPTION_CONFIRMEE|Le client a confirmé avoir bien reçu la commande #38."
                + " Vous pouvez la clôturer.", notifications.get(0));
        assertEquals(1, pushs.size());
        assertTrue(pushs.get(0).startsWith(PRESTATAIRE + "|✅ Réception confirmée|"));
        assertTrue(pushs.get(0).endsWith("|RECEPTION_CONFIRMEE"));
    }

    @Test
    void unEchecDuPushNAnnuleJamaisLaConfirmationDuClient() {
        enLivraisonPayee();
        mission("TERMINEE", "LIVRAISON");
        pushEnPanne = true;
        service().confirmerReception(COMMANDE, client(CLIENT));
        assertNotNull(commande.getReceptionConfirmeeLe());
        assertEquals(StatutCommande.EN_COURS, commande.getStatutCommande());
        assertEquals(1, notifications.size());
        assertTrue(pushs.isEmpty());
    }

    @Test
    void leClientNeConfirmeQuUneFois() {
        enLivraisonPayee();
        mission("TERMINEE", "LIVRAISON");
        service().confirmerReception(COMMANDE, client(CLIENT));
        IllegalArgumentException e = refus(() -> service().confirmerReception(COMMANDE, client(CLIENT)));
        assertEquals("Vous avez déjà confirmé la réception de votre commande", e.getMessage());
        assertEquals(1, commandesEnregistrees);
        assertEquals(1, evenements.size());
        assertEquals(1, notifications.size());
    }

    @Test
    void lePrestataireNePeutPasConfirmerALaPlaceDuClient() {
        enLivraisonPayee();
        mission("TERMINEE", "LIVRAISON");
        assertThrows(MissionAgent.AccesRefuse.class, () -> service().confirmerReception(COMMANDE, prestataire()));
        assertThrows(MissionAgent.AccesRefuse.class, () -> service().confirmerReception(COMMANDE, admin()));
        assertNull(commande.getReceptionConfirmeeLe());
        rienNAChange(StatutCommande.EN_COURS, "livraison");
    }

    // ═════════ Après la confirmation du client : le prestataire clôture ═════════

    @Test
    void apresLaConfirmationDuClientLePrestataireVoitLeBoutonEtLaPhrase() {
        enLivraisonPayee();
        livreEtConfirme();
        LivraisonClientDTO etat = service().etat(COMMANDE, prestataire());
        assertTrue(etat.getReceptionConfirmee());
        assertTrue(etat.getPeutCloturer());
        assertEquals("Le client a confirmé avoir bien reçu sa commande : tout est conforme. Vous pouvez la clôturer.",
                etat.getMessage());
    }

    @Test
    void lePrestataireClotureApresLaConfirmationDuClient() {
        enLivraisonPayee();
        livreEtConfirme();
        LivraisonClientDTO apres = service().cloturerParLePrestataire(COMMANDE, prestataire());
        assertEquals(StatutCommande.CLOTUREE, commande.getStatutCommande());
        assertNull(commande.getEtapeCourante());
        assertEquals(1, commandesEnregistrees);
        assertFalse(apres.getEnLivraison());
        assertFalse(apres.getPeutCloturer());
        assertFalse(apres.getPeutConfirmer());
        assertNull(apres.getMessage());
        assertEquals(1, evenements.size());
        assertEquals(COMMANDE + "|EN_COURS|CLOTUREE|CLOTURE_PRESTATAIRE|Le prestataire clôture la commande :"
                + " réception confirmée par le client, paiement reçu|" + PRESTATAIRE, evenements.get(0));
    }

    @Test
    void leClientEstPreveniQueSaCommandeEstCloturee() {
        enLivraisonPayee();
        livreEtConfirme();
        service().cloturerParLePrestataire(COMMANDE, prestataire());
        assertEquals(1, notifications.size());
        assertEquals(CLIENT + "|COMMANDE_CLOTUREE|Votre commande #38 est clôturée. Merci pour votre confiance !",
                notifications.get(0));
        assertEquals(1, pushs.size());
        assertTrue(pushs.get(0).startsWith(CLIENT + "|✅ Commande clôturée|"));
        assertTrue(pushs.get(0).endsWith("|COMMANDE_CLOTUREE"));
    }

    @Test
    void unEchecDuPushNAnnuleJamaisLaCloture() {
        enLivraisonPayee();
        livreEtConfirme();
        pushEnPanne = true;
        service().cloturerParLePrestataire(COMMANDE, prestataire());
        assertEquals(StatutCommande.CLOTUREE, commande.getStatutCommande());
        assertEquals(1, notifications.size());
        assertTrue(pushs.isEmpty());
    }

    @Test
    void lAdministrateurPeutAussiCloturerApresLaConfirmationEtLeJournalLeDit() {
        enLivraisonPayee();
        livreEtConfirme();
        service().cloturerParLePrestataire(COMMANDE, admin());
        assertEquals(StatutCommande.CLOTUREE, commande.getStatutCommande());
        assertEquals(1, evenements.size());
        assertTrue(evenements.get(0).contains("|CLOTURE_PRESTATAIRE|L'administrateur clôture la commande :"
                + " réception confirmée par le client, paiement reçu|1"), evenements.get(0));
    }

    @Test
    void seulLePrestataireDeLaCommandeOuUnAdministrateurPeutCloturer() {
        enLivraisonPayee();
        livreEtConfirme();
        assertThrows(MissionAgent.AccesRefuse.class, () -> service().cloturerParLePrestataire(COMMANDE, client(CLIENT)));
        assertThrows(MissionAgent.AccesRefuse.class, () -> service().cloturerParLePrestataire(COMMANDE, client(AUTRE_CLIENT)));
        assertThrows(MissionAgent.AccesRefuse.class, () -> service().cloturerParLePrestataire(COMMANDE, autrePrestataire()));
        assertThrows(MissionAgent.AccesRefuse.class, () -> service().cloturerParLePrestataire(COMMANDE, agent()));
        rienNAChange(StatutCommande.EN_COURS, "livraison");
    }

    @Test
    void uneCommandeInconnueEstIntrouvable() {
        enLivraisonPayee();
        livreEtConfirme();
        assertThrows(MissionAgent.Introuvable.class, () -> service().cloturerParLePrestataire(999L, prestataire()));
    }

    @Test
    void cloturerDeuxFoisNeCloturePasDeuxFois() {
        enLivraisonPayee();
        livreEtConfirme();
        service().cloturerParLePrestataire(COMMANDE, prestataire());
        refus(() -> service().cloturerParLePrestataire(COMMANDE, prestataire()));
        assertEquals(1, commandesEnregistrees);
        assertEquals(1, evenements.size());
        assertEquals(1, notifications.size());
    }

    @Test
    void apresLaClotureLeClientNePeutPlusRienConfirmer() {
        enLivraisonPayee();
        livreEtConfirme();
        service().cloturerParLePrestataire(COMMANDE, prestataire());
        IllegalArgumentException e = refus(() -> service().confirmerReception(COMMANDE, client(CLIENT)));
        assertTrue(e.getMessage().contains("pas en cours de livraison"));
        assertEquals(1, evenements.size());
    }

    // ═════════ Avant la confirmation du client : rien ne se clôture ═════════

    @Test
    void sansLaConfirmationDuClientLePrestataireNePeutPasCloturer() {
        enLivraisonPayee();
        mission("TERMINEE", "LIVRAISON");                         // l'agent a livré, le client n'a pas encore confirmé
        LivraisonClientDTO etat = service().etat(COMMANDE, prestataire());
        assertFalse(etat.getReceptionConfirmee());
        assertFalse(etat.getPeutCloturer());
        assertTrue(etat.getMessage().contains("quand le client aura confirmé la réception"));
        IllegalArgumentException e = refus(() -> service().cloturerParLePrestataire(COMMANDE, prestataire()));
        assertEquals(LivraisonClient.MESSAGE_RECEPTION_NON_CONFIRMEE, e.getMessage());
        rienNAChange(StatutCommande.EN_COURS, "livraison");
    }

    @Test
    void tantQueLAgentNAPasFiniLeClientNePeutPasConfirmerNiLePrestataireCloturer() {
        for (String statut : new String[] {"EN_ATTENTE", "CONFIRMEE", "EN_COURS", "REFUSEE"}) {
            remiseAZero();
            missions.clear();
            enLivraisonPayee();
            mission(statut, "LIVRAISON");
            assertFalse(service().etat(COMMANDE, client(CLIENT)).getPeutConfirmer(), statut);
            assertFalse(service().etat(COMMANDE, prestataire()).getPeutCloturer(), statut);
            refus(() -> service().confirmerReception(COMMANDE, client(CLIENT)));
            IllegalArgumentException e = refus(() -> service().cloturerParLePrestataire(COMMANDE, prestataire()));
            assertEquals(LivraisonClient.MESSAGE_RECEPTION_NON_CONFIRMEE, e.getMessage(), statut);
            rienNAChange(StatutCommande.EN_COURS, "livraison");
        }
    }

    @Test
    void sansAucuneMissionOnNeClotureRienNonPlus() {
        enLivraisonPayee();
        assertFalse(service().etat(COMMANDE, prestataire()).getPeutCloturer());
        IllegalArgumentException e = refus(() -> service().cloturerParLePrestataire(COMMANDE, prestataire()));
        assertEquals(LivraisonClient.MESSAGE_RECEPTION_NON_CONFIRMEE, e.getMessage());
        rienNAChange(StatutCommande.EN_COURS, "livraison");
    }

    // ═════════ Le paiement doit être reçu ═════════

    @Test
    void sansPaiementEnregistreOnNeClotureRienMemeSiLeClientAConfirme() {
        enLivraisonPayee();
        livreEtConfirme();
        paiement = null;
        assertFalse(service().etat(COMMANDE, prestataire()).getPeutCloturer());
        IllegalArgumentException e = refus(() -> service().cloturerParLePrestataire(COMMANDE, prestataire()));
        assertEquals(LivraisonClient.MESSAGE_PAIEMENT_NON_RECU, e.getMessage());
        rienNAChange(StatutCommande.EN_COURS, "livraison");
    }

    @Test
    void unPaiementEnEspecesNonConfirmeNeSuffitPas() {
        enLivraisonPayee();
        livreEtConfirme();
        paiement = encaisse(StatutPaiement.EN_ATTENTE);
        assertFalse(service().etat(COMMANDE, prestataire()).getPeutCloturer());
        IllegalArgumentException e = refus(() -> service().cloturerParLePrestataire(COMMANDE, prestataire()));
        assertEquals(LivraisonClient.MESSAGE_PAIEMENT_NON_RECU, e.getMessage());
        rienNAChange(StatutCommande.EN_COURS, "livraison");
    }

    @Test
    void auPaiementLeClientAChoisiLaLivraisonMaisRienNEstEncoreEncaisse() {
        unPressing();
        uneCommande(StatutCommande.ATTENTE_PAIEMENT, null, true, ETAPES_PRESSING);
        paiement = encaisse(StatutPaiement.EN_ATTENTE);          // espèces enregistrées, pas encore confirmées
        commande.setReceptionConfirmeeLe(LocalDateTime.of(2026, 12, 19, 14, 0));
        assertFalse(service().etat(COMMANDE, prestataire()).getPeutCloturer());
        IllegalArgumentException e = refus(() -> service().cloturerParLePrestataire(COMMANDE, prestataire()));
        assertEquals(LivraisonClient.MESSAGE_PAIEMENT_NON_RECU, e.getMessage());
        rienNAChange(StatutCommande.ATTENTE_PAIEMENT, null);
    }

    // ═════════ Ce qui n'est pas une livraison à clôturer ═════════

    @Test
    void uneCommandeQuiNEstPasEnLivraisonNeSeCloturePas() {
        unPressing();
        uneCommande(StatutCommande.EN_COURS, "traitement", null, ETAPES_PRESSING);
        paiement = encaisse(StatutPaiement.EFFECTUE);
        commande.setReceptionConfirmeeLe(LocalDateTime.of(2026, 12, 19, 14, 0));
        assertFalse(service().etat(COMMANDE, prestataire()).getPeutCloturer());
        IllegalArgumentException e = refus(() -> service().cloturerParLePrestataire(COMMANDE, prestataire()));
        assertEquals("Cette commande n'est pas en cours de livraison à domicile.", e.getMessage());
        rienNAChange(StatutCommande.EN_COURS, "traitement");
    }

    @Test
    void sansLivraisonDemandeeLaCommandeNEstPasEnLivraison() {
        enLivraisonPayee();
        livreEtConfirme();
        commande.setLivraisonDemandee(false);
        assertFalse(service().etat(COMMANDE, prestataire()).getPeutCloturer());
        refus(() -> service().cloturerParLePrestataire(COMMANDE, prestataire()));
        rienNAChange(StatutCommande.EN_COURS, "livraison");
    }

    @Test
    void unServiceSansLivraisonADomicileNAPasCeBouton() {
        unPressing();
        uneCommande(StatutCommande.EN_COURS, "reparation", true, ETAPES_REPARATION);
        paiement = encaisse(StatutPaiement.EFFECTUE);
        commande.setReceptionConfirmeeLe(LocalDateTime.of(2026, 12, 19, 14, 0));
        LivraisonClientDTO etat = service().etat(COMMANDE, prestataire());
        assertFalse(etat.getPossible());
        assertFalse(etat.getPeutCloturer());
        assertFalse(etat.getReceptionConfirmee());
        IllegalArgumentException e = refus(() -> service().cloturerParLePrestataire(COMMANDE, prestataire()));
        assertEquals("Cette commande n'a pas de livraison à domicile", e.getMessage());
        rienNAChange(StatutCommande.EN_COURS, "reparation");
    }

    @Test
    void uneCommandeDejaClotureeAnnuleeOuEnLitigeNeSeCloturePasDeNouveau() {
        enLivraisonPayee();
        livreEtConfirme();
        commande.setStatutCommande(StatutCommande.CLOTUREE);
        assertEquals("La commande est déjà clôturée.",
                refus(() -> service().cloturerParLePrestataire(COMMANDE, prestataire())).getMessage());
        commande.setStatutCommande(StatutCommande.ANNULEE);
        assertEquals("La commande est annulée : elle ne peut pas être clôturée.",
                refus(() -> service().cloturerParLePrestataire(COMMANDE, prestataire())).getMessage());
        commande.setStatutCommande(StatutCommande.LITIGE);
        assertEquals("Un litige est ouvert sur cette commande : il se règle depuis le litige.",
                refus(() -> service().cloturerParLePrestataire(COMMANDE, prestataire())).getMessage());
        assertEquals(0, commandesEnregistrees);
        assertTrue(evenements.isEmpty());
    }

    // ═════════ Ce que voit chacun ═════════

    @Test
    void leClientNeVoitJamaisLeBoutonDeClotureMemeApresSaConfirmation() {
        enLivraisonPayee();
        mission("TERMINEE", "LIVRAISON");
        assertFalse(service().etat(COMMANDE, client(CLIENT)).getPeutCloturer());
        service().confirmerReception(COMMANDE, client(CLIENT));
        LivraisonClientDTO etat = service().etat(COMMANDE, client(CLIENT));
        assertTrue(etat.getReceptionConfirmee());
        assertFalse(etat.getPeutCloturer());
        assertFalse(etat.getPeutConfirmer());
    }

    @Test
    void leClientGardeSaConfirmationDeReceptionTantQuIlNAPasConfirme() {
        enLivraisonPayee();
        mission("TERMINEE", "LIVRAISON");
        LivraisonClientDTO etat = service().etat(COMMANDE, client(CLIENT));
        assertTrue(etat.getPeutConfirmer());
        assertFalse(etat.getReceptionConfirmee());
        assertTrue(etat.getMessage().contains("confirmez la réception"));
        assertFalse(etat.getMessage().contains("clôtur"));
    }

    @Test
    void lePrestataireVoitLeBoutonSeulementApresLaConfirmationDuClient() {
        unPressing();
        paiement = null;
        uneCommande(StatutCommande.CONFIRMEE, null, null, ETAPES_PRESSING);
        assertFalse(service().etat(COMMANDE, prestataire()).getPeutCloturer());
        uneCommande(StatutCommande.ATTENTE_PAIEMENT, null, true, ETAPES_PRESSING);
        assertFalse(service().etat(COMMANDE, prestataire()).getPeutCloturer());
        enLivraisonPayee();
        assertFalse(service().etat(COMMANDE, prestataire()).getPeutCloturer(), "payée mais le client n'a pas confirmé");
        livreEtConfirme();
        assertTrue(service().etat(COMMANDE, prestataire()).getPeutCloturer());
        assertTrue(service().etat(COMMANDE, admin()).getPeutCloturer());
        commande.setStatutCommande(StatutCommande.CLOTUREE);
        assertFalse(service().etat(COMMANDE, prestataire()).getPeutCloturer());
    }

    @Test
    void laMissionDeCollecteNeCompteJamaisPourLaConfirmation() {
        enLivraisonPayee();
        mission("TERMINEE", "COLLECTE");
        assertFalse(service().etat(COMMANDE, client(CLIENT)).getPeutConfirmer());
        refus(() -> service().confirmerReception(COMMANDE, client(CLIENT)));
        assertNull(commande.getReceptionConfirmeeLe());
    }
}