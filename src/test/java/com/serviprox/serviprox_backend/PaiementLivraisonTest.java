package com.serviprox.serviprox_backend;

import com.serviprox.serviprox_backend.config.MissionDefauts;
import com.serviprox.serviprox_backend.dto.NotificationDTO;
import com.serviprox.serviprox_backend.dto.PaiementDTO;
import com.serviprox.serviprox_backend.entity.Affectation;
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
import com.serviprox.serviprox_backend.service.LivraisonClientService;
import com.serviprox.serviprox_backend.service.NotificationService;
import com.serviprox.serviprox_backend.service.PaiementService;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Ce que devient la commande quand le client paie : livraison à domicile demandée → elle part en livraison
 * (et n'est PAS clôturée), retrait ou service sans livraison → clôturée comme avant.
 * C'est le défaut constaté sur la commande #38 : payée puis clôturée sans que l'agent ait livré.
 * Sans base de données ni Spring : les dépôts sont de petites doublures en mémoire.
 */
class PaiementLivraisonTest {

    private static final long PRESTATAIRE = 5L;
    private static final long CLIENT = 7L;
    private static final long COMMANDE = 38L;

    private static final String ETAPES_PRESSING =
            "[\"CREE\",\"CONFIRMEE\",\"collecte\",\"traitement\",\"ATTENTE_PAIEMENT\",\"livraison\",\"CLOTUREE\"]";
    private static final String ETAPES_REPARATION =
            "[\"CREE\",\"CONFIRMEE\",\"diagnostic\",\"reparation\",\"restitution\",\"ATTENTE_PAIEMENT\",\"CLOTUREE\"]";

    private Commande commande;
    private ConfigPrestataire config;
    private Paiement paiement;                                   // le paiement enregistré, s'il y en a un
    private final List<String> notifications = new ArrayList<>();
    private final List<String> pushs = new ArrayList<>();
    private final List<String> evenements = new ArrayList<>();

    private final CommandeRepository commandes = (CommandeRepository) Proxy.newProxyInstance(
            CommandeRepository.class.getClassLoader(), new Class<?>[] {CommandeRepository.class},
            (proxy, m, args) -> {
                switch (m.getName()) {
                    case "findById":
                        return commande != null && Objects.equals(commande.getId(), args[0])
                                ? Optional.of(commande) : Optional.empty();
                    case "save":
                        return args[0];
                    default:
                        throw new UnsupportedOperationException(m.getName());
                }
            });

    private final AffectationRepository affectations = (AffectationRepository) Proxy.newProxyInstance(
            AffectationRepository.class.getClassLoader(), new Class<?>[] {AffectationRepository.class},
            (proxy, m, args) -> {
                if (m.getName().equals("findByCommandeId")) {
                    return new ArrayList<Affectation>();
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
                switch (m.getName()) {
                    case "findByCommandeId":
                        return Optional.ofNullable(paiement);
                    case "findById":
                        return paiement != null && Objects.equals(paiement.getId(), args[0])
                                ? Optional.of(paiement) : Optional.empty();
                    case "save":
                        paiement = (Paiement) args[0];
                        if (paiement.getId() == null) {
                            paiement.setId(900L);
                        }
                        return paiement;
                    default:
                        throw new UnsupportedOperationException(m.getName());
                }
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
            pushs.add(userId + "|" + titre + "|" + corps + "|" + type);
        }
    };

    private final EvenementSuiviService evenementService = new EvenementSuiviService(null, null) {
        @Override
        public EvenementSuivi enregistrer(Long commandeId, String ancienStatut, String nouveauStatut,
                                          String type, String message, Long acteurId) {
            evenements.add(commandeId + "|" + ancienStatut + "|" + nouveauStatut + "|" + type);
            return null;
        }
    };

    private PaiementService service() {
        LivraisonClientService livraison = new LivraisonClientService(commandes, affectations, configs, paiements,
                notificationService, fcmService, evenementService);
        return new PaiementService(paiements, commandes, notificationService, fcmService, livraison);
    }

    // ── Les données ─────────────────────────────────────────────

    /** Une commande au paiement ; le service est un pressing avec agents (sa configuration propose la livraison). */
    private void auPaiement(String etapes, Boolean livraisonDemandee) {
        ConfigurationService s = new ConfigurationService();
        s.setTypeService("pressing");
        s.setAvecAgent(true);
        s.setMissionsAgent(MissionDefauts.PRESSING);
        config = new ConfigPrestataire();
        config.setConfigurationService(s);

        Client client = new Client();
        client.setId(CLIENT);
        Prestataire presta = new Prestataire();
        presta.setId(PRESTATAIRE);
        commande = new Commande();
        commande.setId(COMMANDE);
        commande.setClient(client);
        commande.setPrestataire(presta);
        commande.setStatutCommande(StatutCommande.ATTENTE_PAIEMENT);
        commande.setEtapesEffectives(etapes);
        commande.setLivraisonDemandee(livraisonDemandee);
        paiement = null;
    }

    private PaiementDTO payer(String mode) {
        return service().creerPaiement(COMMANDE, 2100.0, mode, null, "TX-1");
    }

    private boolean notifie(long destinataire, String type, String extrait) {
        return notifications.stream().anyMatch(n -> n.startsWith(destinataire + "|" + type + "|") && n.contains(extrait));
    }

    // ═════════ Paiement en ligne ═════════

    @Test
    void enLigneAvecLivraisonLaCommandePartEnLivraisonSansEtreCloturee() {
        auPaiement(ETAPES_PRESSING, true);
        PaiementDTO dto = payer("WAVE");
        assertEquals(StatutCommande.EN_COURS, commande.getStatutCommande(), "plus de clôture directe");
        assertEquals("livraison", commande.getEtapeCourante());
        assertEquals("EFFECTUE", dto.getStatut());
        assertEquals(StatutPaiement.EFFECTUE, paiement.getStatut());
        assertTrue(notifie(PRESTATAIRE, "PAIEMENT_RECU", "confiez la livraison à un agent"));
        assertEquals(1, evenements.size());
        assertTrue(evenements.get(0).contains("PAIEMENT_LIVRAISON"));
    }

    @Test
    void enLigneAvecRetraitLaCommandeEstCloturee() {
        auPaiement(ETAPES_PRESSING, false);
        payer("ORANGE_MONEY");
        assertEquals(StatutCommande.CLOTUREE, commande.getStatutCommande());
        assertNull(commande.getEtapeCourante());
        assertEquals(StatutPaiement.EFFECTUE, paiement.getStatut());
        assertFalse(notifie(PRESTATAIRE, "PAIEMENT_RECU", "livraison"));
        assertTrue(evenements.isEmpty());
    }

    @Test
    void enLigneSansChoixLePaiementEstRefuseEtRienNEstEnregistre() {
        auPaiement(ETAPES_PRESSING, null);
        LivraisonClientService.ChoixRequis e = assertThrows(LivraisonClientService.ChoixRequis.class,
                () -> payer("YAS"));
        assertTrue(e.getMessage().contains("livraison à domicile ou retrait"));
        assertNull(paiement, "aucun paiement enregistré");
        assertEquals(StatutCommande.ATTENTE_PAIEMENT, commande.getStatutCommande());
        assertTrue(notifications.isEmpty());
        assertTrue(pushs.isEmpty());
    }

    @Test
    void unServiceSansLivraisonSeCloturecommeAvantSansAucunChoix() {
        auPaiement(ETAPES_REPARATION, null);
        payer("WAVE");
        assertEquals(StatutCommande.CLOTUREE, commande.getStatutCommande());
        assertNull(commande.getEtapeCourante());
        assertTrue(evenements.isEmpty());
    }

    @Test
    void onNePeutPasPayerDeuxFois() {
        auPaiement(ETAPES_PRESSING, true);
        payer("WAVE");
        assertThrows(RuntimeException.class, () -> payer("WAVE"));
    }

    // ═════════ Paiement en espèces ═════════

    @Test
    void enEspecesAvecLivraisonLaCommandeAttendQueLePrestataireConfirmeLArgent() {
        auPaiement(ETAPES_PRESSING, true);
        PaiementDTO dto = payer("ESPECES");
        assertEquals(StatutPaiement.EN_ATTENTE, paiement.getStatut());
        assertEquals(StatutCommande.ATTENTE_PAIEMENT, commande.getStatutCommande(), "l'argent n'est pas encore là");
        assertNull(commande.getEtapeCourante());
        assertTrue(notifie(PRESTATAIRE, "PAIEMENT_RECU", "Une fois l'argent reçu, confirmez le paiement"));

        service().confirmerPaiement(dto.getId());
        assertEquals(StatutPaiement.EFFECTUE, paiement.getStatut());
        assertEquals(StatutCommande.EN_COURS, commande.getStatutCommande());
        assertEquals("livraison", commande.getEtapeCourante());
        assertTrue(notifie(CLIENT, "PAIEMENT_CONFIRME", "va être livrée à domicile"));
        assertTrue(notifie(PRESTATAIRE, "PAIEMENT_CONFIRME", "Assignez un agent pour la livraison"));
        assertFalse(notifie(CLIENT, "PAIEMENT_CONFIRME", "clôturée"));
    }

    @Test
    void enEspecesAvecRetraitLaCommandeEstCloturee() {
        auPaiement(ETAPES_PRESSING, false);
        PaiementDTO dto = payer("ESPECES");
        assertEquals(StatutCommande.CLOTUREE, commande.getStatutCommande());
        service().confirmerPaiement(dto.getId());
        assertEquals(StatutCommande.CLOTUREE, commande.getStatutCommande());
        assertTrue(notifie(CLIENT, "PAIEMENT_CONFIRME", "est clôturée"));
        assertTrue(notifie(PRESTATAIRE, "PAIEMENT_CONFIRME", "La commande est clôturée"));
        assertFalse(notifie(PRESTATAIRE, "PAIEMENT_CONFIRME", "livraison"));
    }

    @Test
    void enEspecesSansChoixLePrestataireEncaisseCommeUnRetrait() {
        // Le client est au comptoir : le prestataire enregistre l'argent reçu, sans passer par le choix de l'application
        auPaiement(ETAPES_PRESSING, null);
        PaiementDTO dto = payer("ESPECES");
        service().confirmerPaiement(dto.getId());
        assertEquals(StatutCommande.CLOTUREE, commande.getStatutCommande());
        assertNull(commande.getEtapeCourante());
    }

    // ═════════ Confirmation par le prestataire ═════════

    @Test
    void confirmerUnPaiementEnLigneNeRamenePasLaCommandeEnArriere() {
        auPaiement(ETAPES_PRESSING, true);
        PaiementDTO dto = payer("WAVE");
        assertEquals(StatutCommande.EN_COURS, commande.getStatutCommande());

        service().confirmerPaiement(dto.getId());
        assertEquals(StatutCommande.EN_COURS, commande.getStatutCommande(),
                "la confirmation du prestataire ne clôture pas une commande en cours de livraison");
        assertEquals("livraison", commande.getEtapeCourante());
        assertTrue(paiement.getConfirmePrestataire());
        assertTrue(notifie(CLIENT, "PAIEMENT_CONFIRME", "va être livrée à domicile"));
        assertTrue(notifie(PRESTATAIRE, "PAIEMENT_CONFIRME", "si ce n'est pas déjà fait"));
        assertEquals(1, evenements.size(), "le départ en livraison n'est journalisé qu'une fois");
    }

    @Test
    void confirmerUnPaiementNeToucheJamaisUneCommandeQuiNEstPlusAuPaiement() {
        for (StatutCommande statut : new StatutCommande[] {StatutCommande.LITIGE, StatutCommande.ANNULEE,
                StatutCommande.EN_COURS}) {
            auPaiement(ETAPES_PRESSING, true);
            PaiementDTO dto = payer("ESPECES");
            commande.setStatutCommande(statut);
            commande.setEtapeCourante("traitement");
            evenements.clear();
            service().confirmerPaiement(dto.getId());
            assertEquals(statut, commande.getStatutCommande(), statut.name());
            assertEquals("traitement", commande.getEtapeCourante(), statut.name());
            assertTrue(evenements.isEmpty(), statut.name());
        }
    }

    @Test
    void confirmerUnPaiementEnLigneApresRetraitLaisseLaCommandeCloturee() {
        auPaiement(ETAPES_PRESSING, false);
        PaiementDTO dto = payer("WAVE");
        service().confirmerPaiement(dto.getId());
        assertEquals(StatutCommande.CLOTUREE, commande.getStatutCommande());
        assertTrue(notifie(CLIENT, "PAIEMENT_CONFIRME", "est clôturée"));
    }

    @Test
    void confirmerUnPaiementInconnuEstRefuse() {
        auPaiement(ETAPES_PRESSING, true);
        assertThrows(RuntimeException.class, () -> service().confirmerPaiement(12345L));
    }
}