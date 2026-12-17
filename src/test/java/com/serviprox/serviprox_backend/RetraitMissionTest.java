package com.serviprox.serviprox_backend;

import com.serviprox.serviprox_backend.dto.NotificationDTO;
import com.serviprox.serviprox_backend.entity.Affectation;
import com.serviprox.serviprox_backend.entity.Agent;
import com.serviprox.serviprox_backend.entity.Commande;
import com.serviprox.serviprox_backend.entity.EvenementSuivi;
import com.serviprox.serviprox_backend.repository.AffectationRepository;
import com.serviprox.serviprox_backend.repository.AgentRepository;
import com.serviprox.serviprox_backend.service.EvenementSuiviService;
import com.serviprox.serviprox_backend.service.FcmService;
import com.serviprox.serviprox_backend.service.NotificationService;
import com.serviprox.serviprox_backend.service.RetraitMission;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.lang.reflect.Proxy;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * Retirer une mission à l'agent qui n'a pas répondu, pour la confier à un autre.
 * Sans base de données et sans Spring : les dépôts sont de petites doublures en mémoire,
 * les services de notification, de push et de journal enregistrent seulement ce qu'on leur demande.
 */
class RetraitMissionTest {

    private static final long PRESTATAIRE = 5L;

    // ── Ce qui s'est passé ──────────────────────────────────────
    private final List<Affectation> base = new ArrayList<>();      // la table « affectations »
    private final List<Long> agentsEnregistres = new ArrayList<>();
    private final List<String> notifications = new ArrayList<>();
    private final List<String> pushs = new ArrayList<>();
    private final List<String> evenements = new ArrayList<>();
    private boolean pushEnPanne = false;

    // ── Les doublures ───────────────────────────────────────────
    private final AffectationRepository affectations = (AffectationRepository) Proxy.newProxyInstance(
            AffectationRepository.class.getClassLoader(), new Class<?>[] {AffectationRepository.class},
            (proxy, m, args) -> {
                switch (m.getName()) {
                    case "findByCommandeIdAndTypeAffectation":
                        return base.stream()
                                .filter(a -> a.getCommande() != null
                                        && Objects.equals(a.getCommande().getId(), args[0])
                                        && Objects.equals(a.getTypeAffectation(), args[1]))
                                .findFirst();
                    case "findByAgentId":
                        return base.stream()
                                .filter(a -> a.getAgent() != null && Objects.equals(a.getAgent().getId(), args[0]))
                                .collect(Collectors.toList());
                    case "delete":
                        base.removeIf(x -> x == args[0]);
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
                if (m.getName().equals("save")) {
                    agentsEnregistres.add(((Agent) args[0]).getId());
                    return args[0];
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

    private RetraitMission service(int delaiMinutes) {
        return new RetraitMission(affectations, agents, notificationService, fcmService, evenementService,
                delaiMinutes);
    }

    // ── Les données ─────────────────────────────────────────────
    private static Agent agent(long id, String prenom, String nom, Boolean disponible) {
        Agent a = new Agent();
        a.setId(id);
        a.setPrenom(prenom);
        a.setNom(nom);
        a.setTelephone("77 000 00 0" + id);
        a.setDisponibilite(disponible);
        return a;
    }

    private static Commande commande(long id) {
        Commande c = new Commande();
        c.setId(id);
        return c;
    }

    private Affectation mission(long id, Commande commande, Agent agent, String statut, String type,
                                LocalDateTime envoyee) {
        Affectation a = new Affectation();
        a.setId(id);
        a.setCommande(commande);
        a.setAgent(agent);
        a.setStatut(statut);
        a.setTypeAffectation(type);
        a.setDateAffectation(envoyee);
        base.add(a);
        return a;
    }

    private static LocalDateTime ilYaMinutes(int minutes) {
        return LocalDateTime.now().minusMinutes(minutes).minusSeconds(5);
    }

    private static IllegalArgumentException refus(Runnable action) {
        try {
            action.run();
        } catch (IllegalArgumentException e) {
            return e;
        }
        fail("Un refus (IllegalArgumentException) était attendu");
        return null;
    }

    // ═════════ Rien à retirer ═════════

    @Test
    void sansMissionDeCeTypeIlNyARienARetirer() {
        Agent nouveau = agent(2, "Awa", "Sow", true);
        assertFalse(service(5).retirerSiSansReponse(37L, "COLLECTE", nouveau, PRESTATAIRE));
        assertTrue(base.isEmpty());
        assertTrue(notifications.isEmpty());
        assertTrue(evenements.isEmpty());
    }

    @Test
    void uneMissionAccepteeCommenceeOuTermineeNEstJamaisRetiree() {
        for (String statut : new String[] {"CONFIRMEE", "EN_COURS", "TERMINEE"}) {
            base.clear();
            Agent ancien = agent(1, "Moussa", "Diallo", false);
            Affectation m = mission(10, commande(37), ancien, statut, "COLLECTE", ilYaMinutes(30));
            assertFalse(service(5).retirerSiSansReponse(37L, "COLLECTE", agent(2, "Awa", "Sow", true), PRESTATAIRE),
                    statut);
            assertEquals(1, base.size(), statut);
            assertTrue(base.get(0) == m, statut);
            assertEquals(Boolean.FALSE, ancien.getDisponibilite(), statut);
        }
        assertTrue(notifications.isEmpty());
        assertTrue(pushs.isEmpty());
        assertTrue(evenements.isEmpty());
        assertTrue(agentsEnregistres.isEmpty());
    }

    @Test
    void seulLeTypeDemandeEstTouche() {
        Commande c = commande(37);
        Agent a1 = agent(1, "Moussa", "Diallo", false);
        Agent a3 = agent(3, "Ibou", "Fall", false);
        mission(10, c, a1, "EN_ATTENTE", "COLLECTE", ilYaMinutes(9));
        Affectation livraison = mission(11, c, a3, "EN_ATTENTE", "LIVRAISON", ilYaMinutes(9));
        assertTrue(service(5).retirerSiSansReponse(37L, "COLLECTE", agent(2, "Awa", "Sow", true), PRESTATAIRE));
        assertEquals(1, base.size());
        assertTrue(base.get(0) == livraison);
        assertEquals(Boolean.FALSE, a3.getDisponibilite());
    }

    // ═════════ Trop tôt : rien n'est retiré ═════════

    @Test
    void tropTotLaMissionResteAVoirAvecSonAgent() {
        Agent ancien = agent(1, "Moussa", "Diallo", false);
        Affectation m = mission(10, commande(37), ancien, "EN_ATTENTE", "COLLECTE", ilYaMinutes(2));
        IllegalArgumentException e = refus(
                () -> service(5).retirerSiSansReponse(37L, "COLLECTE", agent(2, "Awa", "Sow", true), PRESTATAIRE));
        assertTrue(e.getMessage().startsWith("Moussa Diallo a été prévenu il y a 2 min : attendez encore 3 min"),
                e.getMessage());
        assertEquals(1, base.size());
        assertTrue(base.get(0) == m);
        assertEquals(Boolean.FALSE, ancien.getDisponibilite());
        assertTrue(notifications.isEmpty());
        assertTrue(pushs.isEmpty());
        assertTrue(evenements.isEmpty());
        assertTrue(agentsEnregistres.isEmpty());
    }

    // ═════════ Après l'attente : la mission est retirée ═════════

    @Test
    void apresLAttenteLaMissionEstRetireeEtLAncienAgentRedevientDisponible() {
        Agent ancien = agent(1, "Moussa", "Diallo", false);
        mission(10, commande(37), ancien, "EN_ATTENTE", "COLLECTE", ilYaMinutes(6));
        Agent nouveau = agent(2, "Awa", "Sow", true);

        assertTrue(service(5).retirerSiSansReponse(37L, "COLLECTE", nouveau, PRESTATAIRE));

        assertTrue(base.isEmpty(), "l'ancienne affectation est supprimée");
        assertEquals(Boolean.TRUE, ancien.getDisponibilite());
        assertEquals(List.of(1L), agentsEnregistres);
        assertEquals(Boolean.TRUE, nouveau.getDisponibilite(), "le nouvel agent n'est pas touché ici");
    }

    @Test
    void lAncienAgentEstPrevenuDansLApplicationEtParPush() {
        mission(10, commande(37), agent(1, "Moussa", "Diallo", false), "EN_ATTENTE", "COLLECTE", ilYaMinutes(6));
        service(5).retirerSiSansReponse(37L, "COLLECTE", agent(2, "Awa", "Sow", true), PRESTATAIRE);

        String message = "La mission « Collecte » de la commande #37 a été confiée à un autre agent, "
                + "faute de réponse. Vous n'avez rien à faire.";
        assertEquals(List.of("1|MISSION_RETIREE|" + message), notifications);
        assertEquals(List.of("1|Mission retirée|" + message + "|MISSION_RETIREE"), pushs);
    }

    @Test
    void leJournalDeLaCommandeGardeLaTrace() {
        mission(10, commande(37), agent(1, "Moussa", "Diallo", false), "EN_ATTENTE", "PRISE_EN_CHARGE",
                ilYaMinutes(6));
        service(5).retirerSiSansReponse(37L, "PRISE_EN_CHARGE", agent(2, "Awa", "Sow", true), PRESTATAIRE);

        assertEquals(1, evenements.size());
        assertEquals("37|CREE|CREE|MISSION_RETIREE|Mission « Prise en charge » retirée à Moussa Diallo "
                + "(sans réponse depuis 6 min), puis confiée à Awa Sow|5", evenements.get(0));
    }

    @Test
    void sansAttenteConfigureeLaMissionPeutEtreRetireeTouDeSuite() {
        mission(10, commande(37), agent(1, "Moussa", "Diallo", false), "EN_ATTENTE", "COLLECTE",
                LocalDateTime.now());
        assertTrue(service(0).retirerSiSansReponse(37L, "COLLECTE", agent(2, "Awa", "Sow", true), PRESTATAIRE));
        assertTrue(base.isEmpty());
    }

    @Test
    void uneAncienneLigneSansDateEstRetirableEtLeJournalNeInventeAucuneDuree() {
        mission(10, commande(37), agent(1, "Moussa", "Diallo", false), "EN_ATTENTE", "COLLECTE", null);
        assertTrue(service(5).retirerSiSansReponse(37L, "COLLECTE", agent(2, "Awa", "Sow", true), PRESTATAIRE));
        assertTrue(base.isEmpty());
        assertEquals("37|CREE|CREE|MISSION_RETIREE|Mission « Collecte » retirée à Moussa Diallo, "
                + "puis confiée à Awa Sow|5", evenements.get(0));
    }

    @Test
    void uneMissionSansStatutCompteCommeEnAttente() {
        mission(10, commande(37), agent(1, "Moussa", "Diallo", false), null, "COLLECTE", ilYaMinutes(8));
        assertTrue(service(5).retirerSiSansReponse(37L, "COLLECTE", agent(2, "Awa", "Sow", true), PRESTATAIRE));
    }

    @Test
    void uneMissionSansAgentSeRetireSansPrevenirPersonne() {
        mission(10, commande(37), null, "EN_ATTENTE", "COLLECTE", ilYaMinutes(8));
        assertTrue(service(5).retirerSiSansReponse(37L, "COLLECTE", agent(2, "Awa", "Sow", true), PRESTATAIRE));
        assertTrue(base.isEmpty());
        assertTrue(notifications.isEmpty());
        assertTrue(pushs.isEmpty());
        assertEquals(1, evenements.size());
        assertTrue(evenements.get(0).contains("retirée à l'agent"), evenements.get(0));
    }

    // ═════════ L'ancien agent a-t-il encore du travail ? ═════════

    @Test
    void lAncienAgentQuiAUneAutreMissionActiveResteOccupe() {
        Agent ancien = agent(1, "Moussa", "Diallo", false);
        mission(10, commande(37), ancien, "EN_ATTENTE", "COLLECTE", ilYaMinutes(6));
        mission(11, commande(38), ancien, "CONFIRMEE", "LIVRAISON", ilYaMinutes(60));
        service(5).retirerSiSansReponse(37L, "COLLECTE", agent(2, "Awa", "Sow", true), PRESTATAIRE);
        assertEquals(Boolean.FALSE, ancien.getDisponibilite());
        assertTrue(agentsEnregistres.isEmpty());
        assertEquals(1, base.size());
    }

    @Test
    void uneAutreMissionTermineeOuRefuseeNeRetientPasLAncienAgent() {
        Agent ancien = agent(1, "Moussa", "Diallo", false);
        mission(10, commande(37), ancien, "EN_ATTENTE", "COLLECTE", ilYaMinutes(6));
        mission(11, commande(38), ancien, "TERMINEE", "LIVRAISON", ilYaMinutes(60));
        mission(12, commande(39), ancien, "REFUSEE", "COLLECTE", ilYaMinutes(60));
        service(5).retirerSiSansReponse(37L, "COLLECTE", agent(2, "Awa", "Sow", true), PRESTATAIRE);
        assertEquals(Boolean.TRUE, ancien.getDisponibilite());
    }

    // ═════════ Le nouvel agent ═════════

    @Test
    void leMemeAgentNePeutPasLaRecevoirDeNouveau() {
        Agent ancien = agent(1, "Moussa", "Diallo", false);
        mission(10, commande(37), ancien, "EN_ATTENTE", "COLLECTE", ilYaMinutes(9));
        IllegalArgumentException e = refus(
                () -> service(5).retirerSiSansReponse(37L, "COLLECTE", agent(1, "Moussa", "Diallo", false), PRESTATAIRE));
        assertEquals("Moussa Diallo a déjà cette mission et n'a pas encore répondu : "
                + "choisissez un autre agent, ou appelez-le.", e.getMessage());
        assertEquals(1, base.size());
        assertTrue(notifications.isEmpty());
    }

    @Test
    void unNouvelAgentOccupeNeFaitRienPerdreAuPremier() {
        Agent ancien = agent(1, "Moussa", "Diallo", false);
        mission(10, commande(37), ancien, "EN_ATTENTE", "COLLECTE", ilYaMinutes(9));
        IllegalArgumentException e = refus(
                () -> service(5).retirerSiSansReponse(37L, "COLLECTE", agent(2, "Awa", "Sow", false), PRESTATAIRE));
        assertEquals("Awa Sow n'est pas disponible pour le moment", e.getMessage());
        assertEquals(1, base.size());
        assertEquals(Boolean.FALSE, ancien.getDisponibilite());
        assertTrue(notifications.isEmpty());
        assertTrue(pushs.isEmpty());
        assertTrue(evenements.isEmpty());
    }

    @Test
    void unAgentSansValeurDeDisponibiliteEstConsidereLibre() {
        mission(10, commande(37), agent(1, "Moussa", "Diallo", false), "EN_ATTENTE", "COLLECTE", ilYaMinutes(9));
        assertTrue(service(5).retirerSiSansReponse(37L, "COLLECTE", agent(2, "Awa", "Sow", null), PRESTATAIRE));
    }

    // ═════════ Le push ═════════

    @Test
    void lePushNePartQuApresLaValidationDeLaTransaction() {
        mission(10, commande(37), agent(1, "Moussa", "Diallo", false), "EN_ATTENTE", "COLLECTE", ilYaMinutes(9));
        TransactionSynchronizationManager.initSynchronization();
        try {
            service(5).retirerSiSansReponse(37L, "COLLECTE", agent(2, "Awa", "Sow", true), PRESTATAIRE);
            assertEquals(1, notifications.size(), "la notification dans l'application est dans la transaction");
            assertTrue(pushs.isEmpty(), "pas de push avant la validation");
            for (TransactionSynchronization s : TransactionSynchronizationManager.getSynchronizations()) {
                s.afterCommit();
            }
            assertEquals(1, pushs.size());
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void siLaTransactionEstAnnuleeLAncienAgentNeRecoitAucunPush() {
        mission(10, commande(37), agent(1, "Moussa", "Diallo", false), "EN_ATTENTE", "COLLECTE", ilYaMinutes(9));
        TransactionSynchronizationManager.initSynchronization();
        try {
            service(5).retirerSiSansReponse(37L, "COLLECTE", agent(2, "Awa", "Sow", true), PRESTATAIRE);
            // la suite de l'assignation échoue : la validation (afterCommit) n'a jamais lieu
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
        assertTrue(pushs.isEmpty());
    }

    @Test
    void unPushEnPanneNAnnuleRien() {
        pushEnPanne = true;
        mission(10, commande(37), agent(1, "Moussa", "Diallo", false), "EN_ATTENTE", "COLLECTE", ilYaMinutes(9));
        assertTrue(service(5).retirerSiSansReponse(37L, "COLLECTE", agent(2, "Awa", "Sow", true), PRESTATAIRE));
        assertTrue(base.isEmpty());
        assertEquals(1, notifications.size());
        assertEquals(1, evenements.size());
    }

    // ═════════ Le réglage et l'écran ═════════

    @Test
    void leDelaiVientDuReglageEtResteDansLesBornes() {
        assertEquals(7, service(7).delaiMinutes());
        assertEquals(0, service(0).delaiMinutes());
        assertEquals(5, service(-3).delaiMinutes());
    }

    @Test
    void lEcranVoitLeMemeVerdictQueLeServeur() {
        Affectation recente = mission(10, commande(37), agent(1, "Moussa", "Diallo", false), "EN_ATTENTE",
                "COLLECTE", ilYaMinutes(2));
        Affectation ancienne = mission(11, commande(38), agent(3, "Ibou", "Fall", false), "EN_ATTENTE",
                "COLLECTE", ilYaMinutes(7));
        Affectation acceptee = mission(12, commande(39), agent(4, "Fatou", "Ba", false), "CONFIRMEE",
                "COLLECTE", ilYaMinutes(7));
        RetraitMission s = service(5);
        assertTrue(s.verdict(recente).enAttente());
        assertFalse(s.verdict(recente).retirable());
        assertTrue(s.verdict(ancienne).retirable());
        assertFalse(s.verdict(acceptee).enAttente());
    }
}