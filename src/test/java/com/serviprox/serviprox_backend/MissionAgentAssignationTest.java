package com.serviprox.serviprox_backend;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.serviprox.serviprox_backend.config.MissionDefauts;
import com.serviprox.serviprox_backend.dto.CommandeDTO;
import com.serviprox.serviprox_backend.dto.NotificationDTO;
import com.serviprox.serviprox_backend.dto.TypeMissionDTO;
import com.serviprox.serviprox_backend.entity.Affectation;
import com.serviprox.serviprox_backend.entity.Agent;
import com.serviprox.serviprox_backend.entity.Client;
import com.serviprox.serviprox_backend.entity.Commande;
import com.serviprox.serviprox_backend.entity.ConfigPrestataire;
import com.serviprox.serviprox_backend.entity.ConfigurationService;
import com.serviprox.serviprox_backend.entity.EvenementSuivi;
import com.serviprox.serviprox_backend.entity.Prestataire;
import com.serviprox.serviprox_backend.enums.StatutCommande;
import com.serviprox.serviprox_backend.repository.AffectationRepository;
import com.serviprox.serviprox_backend.repository.AgentRepository;
import com.serviprox.serviprox_backend.repository.CommandeRepository;
import com.serviprox.serviprox_backend.repository.ConfigPrestataireRepository;
import com.serviprox.serviprox_backend.repository.LieuCommandeRepository;
import com.serviprox.serviprox_backend.repository.PreuveRealisationRepository;
import com.serviprox.serviprox_backend.repository.ProfilVitrineRepository;
import com.serviprox.serviprox_backend.service.CommandeService;
import com.serviprox.serviprox_backend.service.EvenementSuiviService;
import com.serviprox.serviprox_backend.service.FcmService;
import com.serviprox.serviprox_backend.service.MissionAgent;
import com.serviprox.serviprox_backend.service.MissionConfig;
import com.serviprox.serviprox_backend.service.MissionProgression;
import com.serviprox.serviprox_backend.service.NotificationService;
import com.serviprox.serviprox_backend.service.RetraitMission;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Le prestataire confie une mission à un agent : le contrôle de saisie « plus de collecte une fois la commande en
 * traitement, plus de livraison une fois la commande clôturée ». Le service avec la base remplacée par de petites
 * doublures en mémoire (pas de Spring, pas de base de données).
 */
class MissionAgentAssignationTest {

    private static final long PRESTATAIRE = 5L;
    private static final long COMMANDE = 38L;
    private static final long AGENT = 11L;

    private static final String ETAPES_PRESSING =
            "[\"CREE\",\"CONFIRMEE\",\"collecte\",\"traitement\",\"ATTENTE_PAIEMENT\",\"livraison\",\"CLOTUREE\"]";
    private static final String ETAPES_REPARATION =
            "[\"CREE\",\"CONFIRMEE\",\"diagnostic\",\"reparation\",\"restitution\",\"ATTENTE_PAIEMENT\",\"CLOTUREE\"]";

    /** Le contrôle a laissé passer : le service est allé jusqu'à CommandeService.assignerAgent. */
    private static final class MissionConfiee extends RuntimeException {
        MissionConfiee(String code) {
            super(code);
        }
    }

    // ── Ce qui s'est passé ──────────────────────────────────────
    private Commande commande;
    private ConfigPrestataire config;
    private Agent agent;
    private final List<Affectation> base = new ArrayList<>();      // la table « affectations »
    private final List<String> faits = new ArrayList<>();          // tout ce que le service a fait en dehors de lire

    // ── Les doublures ───────────────────────────────────────────
    private final AffectationRepository affectations = (AffectationRepository) Proxy.newProxyInstance(
            AffectationRepository.class.getClassLoader(), new Class<?>[] {AffectationRepository.class},
            (proxy, m, args) -> {
                switch (m.getName()) {
                    case "findByCommandeId":
                        return base.stream()
                                .filter(a -> a.getCommande() != null && Objects.equals(a.getCommande().getId(), args[0]))
                                .collect(Collectors.toList());
                    case "findByCommandeIdAndTypeAffectation":
                        return base.stream()
                                .filter(a -> a.getCommande() != null
                                        && Objects.equals(a.getCommande().getId(), args[0])
                                        && Objects.equals(a.getTypeAffectation(), args[1]))
                                .findFirst();
                    case "delete":
                        faits.add("suppression");
                        base.remove(args[0]);
                        return null;
                    case "flush":
                        return null;
                    default:
                        throw new UnsupportedOperationException(m.getName());
                }
            });

    private final AgentRepository agents = (AgentRepository) Proxy.newProxyInstance(
            AgentRepository.class.getClassLoader(), new Class<?>[] {AgentRepository.class},
            (proxy, m, args) -> {
                if (m.getName().equals("findById")) {
                    return agent != null && Objects.equals(agent.getId(), args[0]) ? Optional.of(agent) : Optional.empty();
                }
                throw new UnsupportedOperationException(m.getName());
            });

    private final CommandeRepository commandes = (CommandeRepository) Proxy.newProxyInstance(
            CommandeRepository.class.getClassLoader(), new Class<?>[] {CommandeRepository.class},
            (proxy, m, args) -> {
                if (m.getName().equals("findById")) {
                    return commande != null && Objects.equals(commande.getId(), args[0])
                            ? Optional.of(commande) : Optional.empty();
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

    private final LieuCommandeRepository lieux = (LieuCommandeRepository) Proxy.newProxyInstance(
            LieuCommandeRepository.class.getClassLoader(), new Class<?>[] {LieuCommandeRepository.class},
            (proxy, m, args) -> {
                throw new UnsupportedOperationException(m.getName());
            });

    private final ProfilVitrineRepository vitrines = (ProfilVitrineRepository) Proxy.newProxyInstance(
            ProfilVitrineRepository.class.getClassLoader(), new Class<?>[] {ProfilVitrineRepository.class},
            (proxy, m, args) -> {
                throw new UnsupportedOperationException(m.getName());
            });

    private final PreuveRealisationRepository preuves = (PreuveRealisationRepository) Proxy.newProxyInstance(
            PreuveRealisationRepository.class.getClassLoader(), new Class<?>[] {PreuveRealisationRepository.class},
            (proxy, m, args) -> {
                throw new UnsupportedOperationException(m.getName());
            });

    private final NotificationService notificationService = new NotificationService(null) {
        @Override
        public NotificationDTO envoyer(Long destinataireId, String type, String message) {
            faits.add("notification:" + type);
            return null;
        }
    };

    private final FcmService fcmService = new FcmService(null) {
        @Override
        public void envoyerNotification(Long userId, String titre, String corps, String type) {
            faits.add("push:" + type);
        }
    };

    private final EvenementSuiviService evenementService = new EvenementSuiviService(null, null) {
        @Override
        public EvenementSuivi enregistrer(Long commandeId, String ancienStatut, String nouveauStatut,
                                          String type, String message, Long acteurId) {
            faits.add("journal:" + type);
            return null;
        }
    };

    private final RetraitMission retrait = new RetraitMission(
            affectations, agents, notificationService, fcmService, evenementService, 30) {
        @Override
        public boolean retirerSiSansReponse(Long commandeId, String codeMission, Agent nouvelAgent, Long acteurId) {
            faits.add("retrait:" + codeMission);
            return false;
        }
    };

    private final CommandeService commandeService =
            new CommandeService(null, null, null, null, null, null, null, null, null, null) {
                @Override
                public CommandeDTO assignerAgent(Long commandeId, Long agentId, String typeAffectation) {
                    faits.add("assignerAgent:" + typeAffectation);
                    throw new MissionConfiee(typeAffectation);
                }
            };

    private MissionAgent service() {
        return new MissionAgent(affectations, agents, commandes, lieux, vitrines, configs, preuves,
                notificationService, retrait, fcmService, evenementService, commandeService, new ObjectMapper());
    }

    // ── Les données ─────────────────────────────────────────────

    private static MissionAgent.Acces prestataire() {
        return new MissionAgent.Acces(PRESTATAIRE, false, false, true, false);
    }

    private Commande uneCommande(StatutCommande statut, String etapeCourante, String etapes) {
        Client client = new Client();
        client.setId(7L);
        Prestataire presta = new Prestataire();
        presta.setId(PRESTATAIRE);
        Commande c = new Commande();
        c.setId(COMMANDE);
        c.setClient(client);
        c.setPrestataire(presta);
        c.setStatutCommande(statut);
        c.setEtapeCourante(etapeCourante);
        c.setEtapesEffectives(etapes);
        commande = c;
        return c;
    }

    /** Le service du prestataire : ses missions viennent de la configuration (null : aucune mission configurée). */
    private void leServiceEst(String typeService, String missionsAgent) {
        ConfigurationService s = new ConfigurationService();
        s.setTypeService(typeService);
        s.setAvecAgent(true);
        s.setMissionsAgent(missionsAgent);
        config = new ConfigPrestataire();
        config.setConfigurationService(s);
    }

    private void unAgentDisponible() {
        Prestataire presta = new Prestataire();
        presta.setId(PRESTATAIRE);
        Agent a = new Agent();
        a.setId(AGENT);
        a.setPrenom("Ibrahima");
        a.setNom("Diallo");
        a.setDisponibilite(true);
        a.setPrestataire(presta);
        agent = a;
    }

    private Map<String, TypeMissionDTO> types() {
        Map<String, TypeMissionDTO> parCode = new LinkedHashMap<>();
        for (TypeMissionDTO t : service().typesPourCommande(COMMANDE, prestataire())) {
            parCode.put(t.getCode(), t);
        }
        return parCode;
    }

    private void unPressing(StatutCommande statut, String etapeCourante) {
        leServiceEst("pressing", MissionDefauts.PRESSING);
        uneCommande(statut, etapeCourante, ETAPES_PRESSING);
        unAgentDisponible();
    }

    // ═══════════════════════════════════════════════════════════
    // Ce que voit le prestataire dans la fenêtre « Confier une mission »
    // ═══════════════════════════════════════════════════════════

    @Test
    void enTraitementLaCollecteEstGriseeAvecSaRaisonEtLaLivraisonResteProposee() {
        unPressing(StatutCommande.EN_COURS, "traitement");
        Map<String, TypeMissionDTO> t = types();

        assertFalse(t.get("COLLECTE").getAssignable());
        assertEquals("Plus possible : la commande est déjà passée à l'étape « traitement ».",
                t.get("COLLECTE").getRaisonRefus());
        assertTrue(t.get("LIVRAISON").getAssignable());
        assertNull(t.get("LIVRAISON").getRaisonRefus());
    }

    @Test
    void uneCommandeClotureeNeProposeAucuneMission() {
        unPressing(StatutCommande.CLOTUREE, null);
        Map<String, TypeMissionDTO> t = types();

        for (String code : new String[] {"COLLECTE", "LIVRAISON"}) {
            assertFalse(t.get(code).getAssignable(), code);
            assertEquals("Plus possible : la commande est déjà clôturée.", t.get(code).getRaisonRefus(), code);
        }
    }

    @Test
    void pendantLaCollecteLesDeuxMissionsSontProposees() {
        unPressing(StatutCommande.EN_COURS, "collecte");
        Map<String, TypeMissionDTO> t = types();

        assertTrue(t.get("COLLECTE").getAssignable());
        assertTrue(t.get("LIVRAISON").getAssignable());
        assertNull(t.get("COLLECTE").getRaisonRefus());
    }

    @Test
    void laReparationSuitSesPropresEtapesSansRienDeSpecifique() {
        leServiceEst("reparation", MissionDefauts.REPARATION);
        uneCommande(StatutCommande.EN_COURS, "reparation", ETAPES_REPARATION);
        unAgentDisponible();
        Map<String, TypeMissionDTO> t = types();

        assertFalse(t.get("PRISE_EN_CHARGE").getAssignable());
        assertTrue(t.get("INTERVENTION_SITE").getAssignable());
        assertTrue(t.get("RESTITUTION").getAssignable());
    }

    @Test
    void laListeDesTypesResteReserveeAuPrestataireDeLaCommande() {
        unPressing(StatutCommande.EN_COURS, "traitement");
        MissionAgent.Acces autre = new MissionAgent.Acces(77L, false, false, true, false);
        assertThrows(MissionAgent.AccesRefuse.class, () -> service().typesPourCommande(COMMANDE, autre));
    }

    // ═══════════════════════════════════════════════════════════
    // Le contrôle de saisie : la collecte, une fois la commande en traitement
    // ═══════════════════════════════════════════════════════════

    @Test
    void confierLaCollecteQuandLaCommandeEstEnTraitementEstRefuse() {
        unPressing(StatutCommande.EN_COURS, "traitement");

        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> service().assigner(COMMANDE, AGENT, "COLLECTE", prestataire()));

        assertEquals("« Collecte chez le client » n'est plus possible : "
                + "la commande est déjà passée à l'étape « traitement ».", e.getMessage());
        assertEquals(List.of(), faits, "rien n'a été supprimé, retiré, confié ni envoyé");
    }

    @Test
    void confierLaCollecteAuPaiementOuEnLivraisonEstRefuse() {
        unPressing(StatutCommande.ATTENTE_PAIEMENT, null);
        assertThrows(IllegalArgumentException.class, () -> service().assigner(COMMANDE, AGENT, "COLLECTE", prestataire()));

        unPressing(StatutCommande.EN_COURS, "livraison");
        assertThrows(IllegalArgumentException.class, () -> service().assigner(COMMANDE, AGENT, "COLLECTE", prestataire()));
        assertEquals(List.of(), faits);
    }

    @Test
    void confierLaCollecteAvantOuPendantLaCollecteResteAutorise() {
        for (Object[] position : new Object[][] {
                {StatutCommande.CREE, null}, {StatutCommande.CONFIRMEE, null}, {StatutCommande.EN_COURS, "collecte"}}) {
            faits.clear();
            unPressing((StatutCommande) position[0], (String) position[1]);

            MissionConfiee passe = assertThrows(MissionConfiee.class,
                    () -> service().assigner(COMMANDE, AGENT, "COLLECTE", prestataire()));

            assertEquals("COLLECTE", passe.getMessage());
            assertEquals(List.of("retrait:COLLECTE", "assignerAgent:COLLECTE"), faits, String.valueOf(position[0]));
        }
    }

    // ═══════════════════════════════════════════════════════════
    // Le contrôle de saisie : la livraison, une fois la commande clôturée
    // ═══════════════════════════════════════════════════════════

    @Test
    void confierLaLivraisonQuandLaCommandeEstClotureeEstRefuse() {
        unPressing(StatutCommande.CLOTUREE, null);

        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> service().assigner(COMMANDE, AGENT, "LIVRAISON", prestataire()));

        assertEquals("« Livraison au client » n'est plus possible : la commande est déjà clôturée.", e.getMessage());
        assertEquals(List.of(), faits);
    }

    @Test
    void lesCommandesAnnuleesNAcceptentPlusDeMission() {
        unPressing(StatutCommande.ANNULEE, null);

        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> service().assigner(COMMANDE, AGENT, "COLLECTE", prestataire()));

        assertEquals("« Collecte chez le client » n'est plus possible : la commande est annulée.", e.getMessage());
    }

    @Test
    void leRefusNeTouchePasAUneAffectationRefuseeDejaPresente() {
        // Le contrôle passe AVANT « une affectation refusée est supprimée » : rien ne doit changer
        unPressing(StatutCommande.CLOTUREE, null);
        Affectation ancienne = new Affectation();
        ancienne.setCommande(commande);
        ancienne.setAgent(agent);
        ancienne.setTypeAffectation("LIVRAISON");
        ancienne.setStatut(MissionProgression.REFUSEE);
        base.add(ancienne);

        assertThrows(IllegalArgumentException.class,
                () -> service().assigner(COMMANDE, AGENT, "LIVRAISON", prestataire()));

        assertEquals(List.of(ancienne), base);
        assertEquals(List.of(), faits);
    }

    @Test
    void confierLaLivraisonAvantEtPendantLEtapeDeLivraisonResteAutorise() {
        for (Object[] position : new Object[][] {
                {StatutCommande.EN_COURS, "traitement"},
                {StatutCommande.ATTENTE_PAIEMENT, null},
                {StatutCommande.EN_COURS, "livraison"}}) {
            faits.clear();
            unPressing((StatutCommande) position[0], (String) position[1]);

            MissionConfiee passe = assertThrows(MissionConfiee.class,
                    () -> service().assigner(COMMANDE, AGENT, "LIVRAISON", prestataire()));

            assertEquals("LIVRAISON", passe.getMessage());
            assertEquals(List.of("retrait:LIVRAISON", "assignerAgent:LIVRAISON"), faits, String.valueOf(position[0]));
        }
    }

    // ═══════════════════════════════════════════════════════════
    // Ce qui ne change pas
    // ═══════════════════════════════════════════════════════════

    @Test
    void leTypeInconnuResteRefuseCommeAvant() {
        unPressing(StatutCommande.EN_COURS, "collecte");

        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> service().assigner(COMMANDE, AGENT, "INVENTE", prestataire()));

        assertEquals("Type de mission inconnu pour ce service", e.getMessage());
    }

    @Test
    void unServiceSansMissionConfigureeGardeLaMissionNeutreTantQueLaCommandeEstOuverte() {
        leServiceEst("autre", null);
        uneCommande(StatutCommande.EN_COURS, "traitement", ETAPES_PRESSING);
        unAgentDisponible();

        MissionConfiee passe = assertThrows(MissionConfiee.class,
                () -> service().assigner(COMMANDE, AGENT, "MISSION", prestataire()));
        assertEquals("MISSION", passe.getMessage());
    }

    @Test
    void laMissionNeutreNeSeConfiePlusSurUneCommandeCloturee() {
        leServiceEst("autre", null);
        uneCommande(StatutCommande.CLOTUREE, null, ETAPES_PRESSING);
        unAgentDisponible();

        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> service().assigner(COMMANDE, AGENT, "MISSION", prestataire()));

        assertEquals("« " + MissionConfig.neutre("MISSION").libelle()
                + " » n'est plus possible : la commande est déjà clôturée.", e.getMessage());
        assertEquals(List.of(), faits);
    }

    @Test
    void unAgentDUnAutrePrestataireResteRefuse() {
        unPressing(StatutCommande.EN_COURS, "collecte");
        Prestataire autre = new Prestataire();
        autre.setId(99L);
        agent.setPrestataire(autre);

        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> service().assigner(COMMANDE, AGENT, "COLLECTE", prestataire()));

        assertEquals("Cet agent n'appartient pas à ce prestataire", e.getMessage());
    }
}