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
import com.serviprox.serviprox_backend.repository.AffectationRepository;
import com.serviprox.serviprox_backend.repository.CommandeRepository;
import com.serviprox.serviprox_backend.repository.ConfigPrestataireRepository;
import com.serviprox.serviprox_backend.repository.PaiementRepository;
import com.serviprox.serviprox_backend.service.EvenementSuiviService;
import com.serviprox.serviprox_backend.service.FcmService;
import com.serviprox.serviprox_backend.service.LivraisonClientService;
import com.serviprox.serviprox_backend.service.MissionAgent;
import com.serviprox.serviprox_backend.service.NotificationService;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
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
 * Le client choisit la livraison avant de payer, puis confirme la réception : le service avec la base remplacée
 * par de petites doublures en mémoire (pas de Spring, pas de base de données).
 */
class LivraisonClientServiceTest {

    private static final long CLIENT = 7L;
    private static final long AUTRE_CLIENT = 8L;
    private static final long PRESTATAIRE = 5L;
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

    private static MissionAgent.Acces admin() {
        return new MissionAgent.Acces(1L, true, false, false, false);
    }

    private static MissionAgent.Acces agent() {
        return new MissionAgent.Acces(9L, false, false, false, true);
    }

    private Commande uneCommande(StatutCommande statut, String etapeCourante, Boolean demandee, String etapes) {
        Client client = new Client();
        client.setId(CLIENT);
        Prestataire presta = new Prestataire();
        presta.setId(PRESTATAIRE);
        Commande c = new Commande();
        c.setId(COMMANDE);
        c.setClient(client);
        c.setPrestataire(presta);
        c.setStatutCommande(statut);
        c.setEtapeCourante(etapeCourante);
        c.setLivraisonDemandee(demandee);
        c.setEtapesEffectives(etapes);
        commande = c;
        return c;
    }

    /** Le pressing du prestataire : ses missions viennent de la configuration de départ. */
    private void unPressingAvecAgents(Boolean avecAgentDuPrestataire) {
        ConfigurationService s = new ConfigurationService();
        s.setTypeService("pressing");
        s.setAvecAgent(true);
        s.setMissionsAgent(MissionDefauts.PRESSING);
        config = new ConfigPrestataire();
        config.setConfigurationService(s);
        config.setAvecAgent(avecAgentDuPrestataire);
    }

    private void auPaiement(Boolean demandee) {
        unPressingAvecAgents(null);
        uneCommande(StatutCommande.ATTENTE_PAIEMENT, null, demandee, ETAPES_PRESSING);
    }

    private void enLivraison() {
        unPressingAvecAgents(null);
        uneCommande(StatutCommande.EN_COURS, "livraison", true, ETAPES_PRESSING);
        paiement = new Paiement();
    }

    private Affectation mission(String statut, String type) {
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
        return m;
    }

    private static IllegalArgumentException refus(Runnable action) {
        return assertThrows(IllegalArgumentException.class, action::run);
    }

    // ═════════ Avant le paiement : le client choisit ═════════

    @Test
    void auPaiementLeClientDoitChoisirAvantDePayer() {
        auPaiement(null);
        LivraisonClientDTO etat = service().etat(COMMANDE, client(CLIENT));
        assertTrue(etat.getPossible());
        assertTrue(etat.getChoixRequis());
        assertTrue(etat.getPeutChoisir());
        assertNull(etat.getLivraisonDemandee());
        assertEquals("Souhaitez-vous être livré à domicile ?", etat.getQuestion());
        assertEquals("Oui, livrez-moi", etat.getReponseOui());
        assertEquals("Non, je viendrai récupérer ma commande", etat.getReponseNon());
        assertEquals("LIVRAISON", etat.getCodeMission());
        assertEquals("livraison", etat.getEtapeLivraison());
        assertFalse(etat.getEnLivraison());
        assertFalse(etat.getPeutConfirmer());
    }

    @Test
    void leClientChoisitLaLivraisonLePrestataireEstPrevenu() {
        auPaiement(null);
        LivraisonClientDTO etat = service().choisir(COMMANDE, true, client(CLIENT));
        assertTrue(etat.getLivraisonDemandee());
        assertFalse(etat.getChoixRequis());
        assertTrue(etat.getPeutChoisir(), "il peut encore changer d'avis avant de payer");
        assertEquals(Boolean.TRUE, commande.getLivraisonDemandee());
        assertEquals(StatutCommande.ATTENTE_PAIEMENT, commande.getStatutCommande(), "choisir ne clôture rien");
        assertEquals(1, commandesEnregistrees);
        assertEquals(1, evenements.size());
        assertTrue(evenements.get(0).contains("CHOIX_LIVRAISON"));
        assertTrue(evenements.get(0).contains("demande la livraison à domicile"));
        assertEquals(1, notifications.size());
        assertTrue(notifications.get(0).startsWith(PRESTATAIRE + "|CHOIX_LIVRAISON|Commande #38"));
        assertEquals(1, pushs.size());
    }

    @Test
    void leClientPeutChoisirLeRetraitEtChangerDAvisAvantDePayer() {
        auPaiement(null);
        service().choisir(COMMANDE, false, client(CLIENT));
        assertEquals(Boolean.FALSE, commande.getLivraisonDemandee());
        service().choisir(COMMANDE, true, client(CLIENT));
        assertEquals(Boolean.TRUE, commande.getLivraisonDemandee());
        assertEquals(2, evenements.size());
    }

    @Test
    void repeterLeMemeChoixNeJournalisePasDeuxFois() {
        auPaiement(null);
        service().choisir(COMMANDE, true, client(CLIENT));
        service().choisir(COMMANDE, true, client(CLIENT));
        assertEquals(1, evenements.size());
        assertEquals(1, notifications.size());
    }

    @Test
    void unEchecDuPushNAnnulePasLeChoix() {
        auPaiement(null);
        pushEnPanne = true;
        service().choisir(COMMANDE, true, client(CLIENT));
        assertEquals(Boolean.TRUE, commande.getLivraisonDemandee());
        assertEquals(1, notifications.size());
        assertTrue(pushs.isEmpty());
    }

    @Test
    void seulLeClientDeLaCommandePeutChoisir() {
        auPaiement(null);
        assertThrows(MissionAgent.AccesRefuse.class, () -> service().choisir(COMMANDE, true, client(AUTRE_CLIENT)));
        assertThrows(MissionAgent.AccesRefuse.class, () -> service().choisir(COMMANDE, true, prestataire()));
        assertThrows(MissionAgent.AccesRefuse.class, () -> service().choisir(COMMANDE, true, admin()));
        assertThrows(MissionAgent.AccesRefuse.class, () -> service().choisir(COMMANDE, true, agent()));
        assertNull(commande.getLivraisonDemandee());
    }

    @Test
    void uneCommandeInconnueEstIntrouvable() {
        auPaiement(null);
        assertThrows(MissionAgent.Introuvable.class, () -> service().choisir(999L, true, client(CLIENT)));
        assertThrows(MissionAgent.Introuvable.class, () -> service().etat(999L, client(CLIENT)));
    }

    @Test
    void ApresUnPaiementEnregistreLeChoixNeChangePlus() {
        auPaiement(true);
        paiement = new Paiement();
        LivraisonClientDTO etat = service().etat(COMMANDE, client(CLIENT));
        assertFalse(etat.getPeutChoisir());
        assertFalse(etat.getChoixRequis());
        IllegalArgumentException e = refus(() -> service().choisir(COMMANDE, false, client(CLIENT)));
        assertTrue(e.getMessage().contains("déjà enregistré"));
        assertEquals(Boolean.TRUE, commande.getLivraisonDemandee());
    }

    @Test
    void leChoixSeFaitSeulementAuMomentDuPaiement() {
        unPressingAvecAgents(null);
        uneCommande(StatutCommande.EN_COURS, "traitement", null, ETAPES_PRESSING);
        IllegalArgumentException e = refus(() -> service().choisir(COMMANDE, true, client(CLIENT)));
        assertTrue(e.getMessage().contains("au moment du paiement"));
        assertFalse(service().etat(COMMANDE, client(CLIENT)).getPeutChoisir());
    }

    // ═════════ Quand il n'y a pas de choix à faire ═════════

    @Test
    void unServiceSansEtapeApresLePaiementNAPasDeChoix() {
        unPressingAvecAgents(null);
        uneCommande(StatutCommande.ATTENTE_PAIEMENT, null, null, ETAPES_REPARATION);
        LivraisonClientDTO etat = service().etat(COMMANDE, client(CLIENT));
        assertFalse(etat.getPossible());
        assertFalse(etat.getChoixRequis());
        assertFalse(etat.getPeutChoisir());
        assertNull(etat.getMessage());
        refus(() -> service().choisir(COMMANDE, true, client(CLIENT)));
        service().exigerChoixAvantPaiement(commande);   // aucune exception : le paiement reste libre
    }

    @Test
    void unServiceSansLeChoixDansSaConfigurationNeLePropose() {
        unPressingAvecAgents(null);
        config.getConfigurationService().setMissionsAgent(MissionDefauts.SOINS);   // les soins n'ont pas ce choix
        uneCommande(StatutCommande.ATTENTE_PAIEMENT, null, null, ETAPES_PRESSING);
        assertFalse(service().etat(COMMANDE, client(CLIENT)).getPossible());
        service().exigerChoixAvantPaiement(commande);
    }

    @Test
    void unPrestataireSansAgentNeProposePasLaLivraison() {
        unPressingAvecAgents(false);
        uneCommande(StatutCommande.ATTENTE_PAIEMENT, null, null, ETAPES_PRESSING);
        assertFalse(service().etat(COMMANDE, client(CLIENT)).getPossible());
        service().exigerChoixAvantPaiement(commande);
    }

    @Test
    void sansConfigurationDuPrestataireIlNYAPasDeChoix() {
        config = null;
        uneCommande(StatutCommande.ATTENTE_PAIEMENT, null, null, ETAPES_PRESSING);
        assertFalse(service().etat(COMMANDE, client(CLIENT)).getPossible());
        service().exigerChoixAvantPaiement(commande);
    }

    // ═════════ Le paiement ═════════

    @Test
    void unPaiementEnLigneEstRefuseTantQueLeClientNAPasChoisi() {
        auPaiement(null);
        LivraisonClientService.ChoixRequis e = assertThrows(LivraisonClientService.ChoixRequis.class,
                () -> service().exigerChoixAvantPaiement(commande));
        assertTrue(e.getMessage().contains("livraison à domicile ou retrait"));
    }

    @Test
    void ApresSonChoixLeClientPeutPayer() {
        auPaiement(true);
        service().exigerChoixAvantPaiement(commande);
        auPaiement(false);
        service().exigerChoixAvantPaiement(commande);
    }

    @Test
    void apresLePaiementLaLivraisonDemandeeMetLaCommandeALEtapeDeLivraison() {
        auPaiement(true);
        assertTrue(service().livraisonPrevue(commande));
        assertTrue(service().appliquerSuiteApresPaiement(commande));
        assertEquals(StatutCommande.EN_COURS, commande.getStatutCommande());
        assertEquals("livraison", commande.getEtapeCourante());
        assertEquals(1, evenements.size());
        assertTrue(evenements.get(0).startsWith(COMMANDE + "|ATTENTE_PAIEMENT|EN_COURS|PAIEMENT_LIVRAISON|"));
    }

    @Test
    void apresLePaiementLeRetraitClotureLaCommande() {
        auPaiement(false);
        assertFalse(service().livraisonPrevue(commande));
        assertFalse(service().appliquerSuiteApresPaiement(commande));
        assertEquals(StatutCommande.CLOTUREE, commande.getStatutCommande());
        assertNull(commande.getEtapeCourante());
        assertTrue(evenements.isEmpty());
    }

    @Test
    void sansChoixOuSansServiceDeLivraisonLePaiementCloturecommeAvant() {
        auPaiement(null);
        assertFalse(service().appliquerSuiteApresPaiement(commande));
        assertEquals(StatutCommande.CLOTUREE, commande.getStatutCommande());
        unPressingAvecAgents(null);
        uneCommande(StatutCommande.ATTENTE_PAIEMENT, null, true, ETAPES_REPARATION);   // livraison "demandée" mais rien après
        assertFalse(service().livraisonPrevue(commande));
        assertFalse(service().appliquerSuiteApresPaiement(commande));
        assertEquals(StatutCommande.CLOTUREE, commande.getStatutCommande());
    }

    // ═════════ Après le paiement : suivre la livraison ═════════

    @Test
    void ApresLePaiementLeClientEtLePrestataireVoientCeQuiLesConcerne() {
        enLivraison();
        LivraisonClientDTO client = service().etat(COMMANDE, client(CLIENT));
        assertTrue(client.getEnLivraison());
        assertFalse(client.getPeutConfirmer());
        assertEquals("AUCUNE", client.getStatutMission());
        assertEquals("Paiement reçu. Le prestataire va confier la livraison à un agent.", client.getMessage());
        LivraisonClientDTO presta = service().etat(COMMANDE, prestataire());
        assertEquals("Paiement reçu. Confiez la livraison à un agent.", presta.getMessage());
        assertEquals("Paiement reçu. Confiez la livraison à un agent.", service().etat(COMMANDE, admin()).getMessage());
    }

    @Test
    void unAutreClientEtUnAgentNeVoientPasLaLivraisonDUnAutre() {
        enLivraison();
        assertThrows(MissionAgent.AccesRefuse.class, () -> service().etat(COMMANDE, client(AUTRE_CLIENT)));
        assertThrows(MissionAgent.AccesRefuse.class, () -> service().etat(COMMANDE, agent()));
        assertThrows(MissionAgent.AccesRefuse.class, () -> service().etat(COMMANDE,
                new MissionAgent.Acces(77L, false, false, true, false)), "un autre prestataire");
    }

    @Test
    void leClientNePeutConfirmerQueQuandLAgentATermine() {
        for (String statut : new String[] {"EN_ATTENTE", "CONFIRMEE", "EN_COURS"}) {
            enLivraison();
            missions.clear();
            mission(statut, "LIVRAISON");
            LivraisonClientDTO etat = service().etat(COMMANDE, client(CLIENT));
            assertEquals(statut, etat.getStatutMission());
            assertEquals("Awa Sow", etat.getNomAgent());
            assertFalse(etat.getPeutConfirmer(), statut);
            IllegalArgumentException e = refus(() -> service().confirmerReception(COMMANDE, client(CLIENT)));
            assertTrue(e.getMessage().contains("pas encore indiqué"), statut);
            assertEquals(StatutCommande.EN_COURS, commande.getStatutCommande(), statut);
        }
    }

    @Test
    void sansAucuneMissionLeClientNePeutPasConfirmer() {
        enLivraison();
        assertFalse(service().etat(COMMANDE, client(CLIENT)).getPeutConfirmer());
        refus(() -> service().confirmerReception(COMMANDE, client(CLIENT)));
        assertEquals(StatutCommande.EN_COURS, commande.getStatutCommande());
    }

    @Test
    void uneMissionRefuseeNeSuffitPas() {
        enLivraison();
        mission("REFUSEE", "LIVRAISON");
        LivraisonClientDTO etat = service().etat(COMMANDE, client(CLIENT));
        assertEquals("REFUSEE", etat.getStatutMission());
        assertFalse(etat.getPeutConfirmer());
        assertEquals("L'agent n'a pas pu prendre la livraison. Le prestataire va en confier une autre.", etat.getMessage());
        // Le prestataire en confie une autre : c'est elle qui compte
        mission("CONFIRMEE", "LIVRAISON");
        assertEquals("CONFIRMEE", service().etat(COMMANDE, client(CLIENT)).getStatutMission());
    }

    @Test
    void laMissionDeCollecteNeCompteJamaisPourLaLivraison() {
        enLivraison();
        mission("TERMINEE", "COLLECTE");
        LivraisonClientDTO etat = service().etat(COMMANDE, client(CLIENT));
        assertEquals("AUCUNE", etat.getStatutMission());
        assertFalse(etat.getPeutConfirmer());
    }

    @Test
    void quandLAgentATermineLeClientConfirmeEtLePrestatairePeutEnsuiteCloturer() {
        enLivraison();
        mission("TERMINEE", "LIVRAISON");
        LivraisonClientDTO avant = service().etat(COMMANDE, client(CLIENT));
        assertTrue(avant.getPeutConfirmer());
        assertTrue(avant.getMessage().contains("confirmez la réception"));

        LivraisonClientDTO apres = service().confirmerReception(COMMANDE, client(CLIENT));
        // Depuis le 19/12 : la confirmation du client ne clôture plus la commande, c'est le prestataire qui la clôture
        assertEquals(StatutCommande.EN_COURS, commande.getStatutCommande());
        assertEquals("livraison", commande.getEtapeCourante());
        assertNotNull(commande.getReceptionConfirmeeLe());
        assertEquals(1, commandesEnregistrees);
        assertTrue(apres.getEnLivraison());
        assertTrue(apres.getReceptionConfirmee());
        assertFalse(apres.getPeutConfirmer());
        assertTrue(apres.getMessage().contains("Le prestataire va la clôturer"));
        assertEquals(1, evenements.size());
        assertTrue(evenements.get(0).startsWith(COMMANDE + "|EN_COURS|EN_COURS|RECEPTION_CONFIRMEE|"));
        assertEquals(1, notifications.size());
        assertTrue(notifications.get(0).startsWith(PRESTATAIRE + "|RECEPTION_CONFIRMEE|"));
        assertEquals(1, pushs.size());
        // Le prestataire le sait ; sa clôture (paiement encaissé exigé) est testée dans ClotureParPrestataireTest
        assertTrue(service().etat(COMMANDE, prestataire()).getMessage().contains("Vous pouvez la clôturer"));
    }

    @Test
    void confirmerDeuxFoisNEnregistreQuUneFois() {
        enLivraison();
        mission("TERMINEE", "LIVRAISON");
        service().confirmerReception(COMMANDE, client(CLIENT));
        refus(() -> service().confirmerReception(COMMANDE, client(CLIENT)));
        assertEquals(1, commandesEnregistrees);
        assertEquals(1, evenements.size());
    }

    @Test
    void lePrestataireNePeutPasConfirmerALaPlaceDuClient() {
        enLivraison();
        mission("TERMINEE", "LIVRAISON");
        assertThrows(MissionAgent.AccesRefuse.class, () -> service().confirmerReception(COMMANDE, prestataire()));
        assertThrows(MissionAgent.AccesRefuse.class, () -> service().confirmerReception(COMMANDE, admin()));
        assertThrows(MissionAgent.AccesRefuse.class, () -> service().confirmerReception(COMMANDE, agent()));
        assertThrows(MissionAgent.AccesRefuse.class, () -> service().confirmerReception(COMMANDE, client(AUTRE_CLIENT)));
        assertEquals(StatutCommande.EN_COURS, commande.getStatutCommande());
    }

    @Test
    void onNeConfirmePasUneCommandeQuiNEstPasEnLivraison() {
        auPaiement(true);
        mission("TERMINEE", "LIVRAISON");
        IllegalArgumentException e = refus(() -> service().confirmerReception(COMMANDE, client(CLIENT)));
        assertTrue(e.getMessage().contains("pas en cours de livraison"));
        // Livraison non demandée : rien à confirmer non plus
        enLivraison();
        commande.setLivraisonDemandee(false);
        mission("TERMINEE", "LIVRAISON");
        refus(() -> service().confirmerReception(COMMANDE, client(CLIENT)));
        // Retrait : la commande est déjà clôturée
        enLivraison();
        commande.setStatutCommande(StatutCommande.CLOTUREE);
        mission("TERMINEE", "LIVRAISON");
        refus(() -> service().confirmerReception(COMMANDE, client(CLIENT)));
    }

    @Test
    void unEchecDuPushNAnnuleJamaisLaConfirmation() {
        enLivraison();
        mission("TERMINEE", "LIVRAISON");
        pushEnPanne = true;
        service().confirmerReception(COMMANDE, client(CLIENT));
        assertNotNull(commande.getReceptionConfirmeeLe());
        assertEquals(StatutCommande.EN_COURS, commande.getStatutCommande());
        assertEquals(1, notifications.size());
    }

    // ═════════ La réparation rapporte l'appareil comme le pressing livre la commande (24/12) ═════════

    private static final String ETAPES_REPARATION_AVEC_RETOUR =
            "[\"CREE\",\"CONFIRMEE\",\"diagnostic\",\"reparation\",\"ATTENTE_PAIEMENT\",\"livraison\",\"CLOTUREE\"]";

    private void uneReparationAvecAgents(Boolean avecAgentDuPrestataire) {
        ConfigurationService s = new ConfigurationService();
        s.setTypeService("reparation");
        s.setAvecAgent(false);   // le service de départ travaille sans agent : c'est le prestataire qui en a ou non
        s.setMissionsAgent(MissionDefauts.REPARATION);
        config = new ConfigPrestataire();
        config.setConfigurationService(s);
        config.setAvecAgent(avecAgentDuPrestataire);
    }

    @Test
    void auPaiementLeClientDUneReparationChoisitSiOnLuiRapporteLAppareil() {
        uneReparationAvecAgents(true);
        uneCommande(StatutCommande.ATTENTE_PAIEMENT, null, null, ETAPES_REPARATION_AVEC_RETOUR);
        LivraisonClientDTO etat = service().etat(COMMANDE, client(CLIENT));
        assertTrue(etat.getPossible());
        assertTrue(etat.getChoixRequis());
        assertEquals("Souhaitez-vous qu'on vous rapporte l'appareil à domicile ?", etat.getQuestion());
        assertEquals("Oui, rapportez-moi l'appareil", etat.getReponseOui());
        assertEquals("Non, je viendrai le récupérer à l'atelier", etat.getReponseNon());
        assertEquals("RESTITUTION", etat.getCodeMission());
        assertEquals("livraison", etat.getEtapeLivraison());
        assertThrows(LivraisonClientService.ChoixRequis.class, () -> service().exigerChoixAvantPaiement(commande));
    }

    @Test
    void unReparateurSansAgentNeRapportePasLAppareil() {
        uneReparationAvecAgents(false);
        uneCommande(StatutCommande.ATTENTE_PAIEMENT, null, null, ETAPES_REPARATION_AVEC_RETOUR);
        assertFalse(service().etat(COMMANDE, client(CLIENT)).getPossible());
        service().exigerChoixAvantPaiement(commande);   // aucune exception : le paiement reste libre
    }

    @Test
    void unReparateurQuiNAJamaisActiveLesAgentsHeriteDuServiceEtNeRapportePasLAppareil() {
        uneReparationAvecAgents(null);
        uneCommande(StatutCommande.ATTENTE_PAIEMENT, null, null, ETAPES_REPARATION_AVEC_RETOUR);
        assertFalse(service().etat(COMMANDE, client(CLIENT)).getPossible());
    }

    @Test
    void uneCommandeDeReparationCreeeAvantLeRetourGardeSonComportement() {
        uneReparationAvecAgents(true);
        uneCommande(StatutCommande.ATTENTE_PAIEMENT, null, null, ETAPES_REPARATION);   // rien après le paiement
        assertFalse(service().etat(COMMANDE, client(CLIENT)).getPossible());
        service().exigerChoixAvantPaiement(commande);
    }

    @Test
    void leClientQuiDemandeLeRetourVoitSaCommandePartirEnLivraisonApresLePaiement() {
        uneReparationAvecAgents(true);
        uneCommande(StatutCommande.ATTENTE_PAIEMENT, null, null, ETAPES_REPARATION_AVEC_RETOUR);
        LivraisonClientDTO etat = service().choisir(COMMANDE, true, client(CLIENT));
        assertTrue(etat.getLivraisonDemandee());
        assertTrue(service().appliquerSuiteApresPaiement(commande), "payée : l'appareil est rapporté");
        assertEquals(StatutCommande.EN_COURS, commande.getStatutCommande());
        assertEquals("livraison", commande.getEtapeCourante());
    }

    @Test
    void leClientQuiVientChercherSonAppareilVoitSaCommandeCloturee() {
        uneReparationAvecAgents(true);
        uneCommande(StatutCommande.ATTENTE_PAIEMENT, null, null, ETAPES_REPARATION_AVEC_RETOUR);
        service().choisir(COMMANDE, false, client(CLIENT));
        assertFalse(service().appliquerSuiteApresPaiement(commande), "retrait : rien à livrer");
        assertEquals(StatutCommande.CLOTUREE, commande.getStatutCommande());
    }

    @Test
    void lAppareilRapporteSeConfirmeParLeClientQuandLAgentAFini() {
        uneReparationAvecAgents(true);
        uneCommande(StatutCommande.EN_COURS, "livraison", true, ETAPES_REPARATION_AVEC_RETOUR);
        paiement = new Paiement();
        mission("TERMINEE", "RESTITUTION");
        LivraisonClientDTO avant = service().etat(COMMANDE, client(CLIENT));
        assertTrue(avant.getEnLivraison());
        assertTrue(avant.getPeutConfirmer());
        assertEquals("RESTITUTION", avant.getCodeMission());
        service().confirmerReception(COMMANDE, client(CLIENT));
        assertNotNull(commande.getReceptionConfirmeeLe());
        assertEquals(StatutCommande.EN_COURS, commande.getStatutCommande(), "le prestataire clôture ensuite");
    }
}