package com.serviprox.serviprox_backend;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.serviprox.serviprox_backend.config.MissionDefauts;
import com.serviprox.serviprox_backend.service.LivraisonClient;
import com.serviprox.serviprox_backend.service.LivraisonClient.Option;
import com.serviprox.serviprox_backend.service.LivraisonClient.Situation;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Le client choisit la livraison avant de payer : les règles seules (sans Spring ni base de données).
 * Comme pour les autres règles de la Couche 1, aucun test ne nomme un service : tout vient de la configuration.
 */
class LivraisonClientTest {

    private static final String ETAPES_PRESSING =
            "[\"CREE\",\"CONFIRMEE\",\"collecte\",\"traitement\",\"ATTENTE_PAIEMENT\",\"livraison\",\"CLOTUREE\"]";
    private static final String ETAPES_SANS_LIVRAISON =
            "[\"CREE\",\"CONFIRMEE\",\"diagnostic\",\"reparation\",\"restitution\",\"ATTENTE_PAIEMENT\",\"CLOTUREE\"]";

    // ═════════ Ce que la configuration dit ═════════

    @Test
    void laConfigurationDuPressingLaisseLeClientChoisirLaLivraison() {
        Option o = LivraisonClient.option(MissionDefauts.PRESSING).orElseThrow();
        assertEquals("LIVRAISON", o.code());
        assertEquals("Souhaitez-vous être livré à domicile ?", o.question());
        assertEquals("Oui, livrez-moi", o.reponseOui());
        assertEquals("Non, je viendrai récupérer ma commande", o.reponseNon());
    }

    @Test
    void reparationEtSoinsNOntPasCeChoix() {
        assertTrue(LivraisonClient.option(MissionDefauts.REPARATION).isEmpty());
        assertTrue(LivraisonClient.option(MissionDefauts.SOINS).isEmpty());
    }

    @Test
    void uneConfigurationAbsenteOuAbimeeNeProposeRienEtNeLevePasDErreur() {
        assertTrue(LivraisonClient.option(null).isEmpty());
        assertTrue(LivraisonClient.option("").isEmpty());
        assertTrue(LivraisonClient.option("   ").isEmpty());
        assertTrue(LivraisonClient.option("pas du json").isEmpty());
        assertTrue(LivraisonClient.option("{\"missions\":\"x\"}").isEmpty());
        assertTrue(LivraisonClient.option("{\"missions\":[1,\"a\",null]}").isEmpty());
        assertTrue(LivraisonClient.option("{\"missions\":[{\"optionClient\":true}]}").isEmpty(), "sans code : ignorée");
    }

    @Test
    void sansPhrasesDansLaConfigurationLesPhrasesDeSecoursServent() {
        Option o = LivraisonClient.option(
                "{\"missions\":[{\"code\":\"Livraison express\",\"optionClient\":true,\"etapes\":[]}]}").orElseThrow();
        assertEquals("LIVRAISON_EXPRESS", o.code(), "le code est normalisé comme celui des missions");
        assertEquals("Souhaitez-vous être livré à domicile ?", o.question());
        assertEquals("Oui, livrez-moi", o.reponseOui());
        assertEquals("Non, je viendrai récupérer ma commande", o.reponseNon());
    }

    @Test
    void unNouveauServiceNaitSeulementDeSaConfiguration() {
        // Un service qui n'existe pas dans le code : jardinage, avec ses propres mots. Rien à programmer.
        Option o = LivraisonClient.option("{\"missions\":[{\"code\":\"TONTE\"},"
                + "{\"code\":\"RAMASSAGE\",\"optionClient\":true,\"questionClient\":\"On évacue les déchets verts ?\","
                + "\"reponseOui\":\"Oui, évacuez\",\"reponseNon\":\"Non, je m'en occupe\"}]}").orElseThrow();
        assertEquals("RAMASSAGE", o.code());
        assertEquals("On évacue les déchets verts ?", o.question());
        assertEquals("Oui, évacuez", o.reponseOui());
        assertEquals("Non, je m'en occupe", o.reponseNon());
    }

    @Test
    void laConfigurationPeutEtreUneSimpleListe() {
        assertEquals("X", LivraisonClient.option("[{\"code\":\"x\",\"optionClient\":true}]").orElseThrow().code());
    }

    // ═════════ Ce que la commande dit ═════════

    @Test
    void l_etapeApresLePaiementEstLaLivraisonDuPressing() {
        assertEquals("livraison", LivraisonClient.etapeApresPaiement(ETAPES_PRESSING));
        assertEquals("En_livraison", LivraisonClient.etapeApresPaiement(
                "[\"CREE\",\"CONFIRMEE\",\"En_collecte\",\"En_traitement\",\"ATTENTE_PAIEMENT\",\"En_livraison\",\"CLOTUREE\"]"));
    }

    @Test
    void sansEtapeApresLePaiementIlNYAPasDeChoix() {
        assertNull(LivraisonClient.etapeApresPaiement(ETAPES_SANS_LIVRAISON));
        assertNull(LivraisonClient.etapeApresPaiement("[\"CREE\",\"CONFIRMEE\",\"soin\",\"CLOTUREE\"]"), "pas de paiement");
        assertNull(LivraisonClient.etapeApresPaiement("[\"CREE\",\"ATTENTE_PAIEMENT\"]"), "rien après");
        assertNull(LivraisonClient.etapeApresPaiement((String) null));
        assertNull(LivraisonClient.etapeApresPaiement(""));
        assertNull(LivraisonClient.etapeApresPaiement("pas du json"));
        assertNull(LivraisonClient.etapeApresPaiement((List<String>) null));
        assertNull(LivraisonClient.etapeApresPaiement(List.of("ATTENTE_PAIEMENT", " ")));
    }

    @Test
    void unEtatUniverselNEstJamaisUneEtapeDeLivraison() {
        assertNull(LivraisonClient.etapeApresPaiement(List.of("CREE", "ATTENTE_PAIEMENT", "CLOTUREE")));
        assertNull(LivraisonClient.etapeApresPaiement(List.of("CREE", "ATTENTE_PAIEMENT", "litige")));
    }

    @Test
    void leChoixExisteSeulementSiLeServiceLePropose() {
        Option o = LivraisonClient.option(MissionDefauts.PRESSING).orElseThrow();
        assertTrue(LivraisonClient.possible(o, "livraison", true));
        assertTrue(LivraisonClient.possible(o, "livraison", null), "avecAgent inconnu : on ne s'oppose pas");
        assertFalse(LivraisonClient.possible(o, "livraison", false), "un prestataire sans agent ne livre pas");
        assertFalse(LivraisonClient.possible(o, null, true), "aucune étape après le paiement");
        assertFalse(LivraisonClient.possible(o, " ", true));
        assertFalse(LivraisonClient.possible(null, "livraison", true), "le service ne propose pas ce choix");
    }

    @Test
    void laLivraisonEstPrevueSeulementSiLeClientLaDemandeEtQuUneEtapeSuitLePaiement() {
        assertTrue(LivraisonClient.livraisonPrevue(true, ETAPES_PRESSING));
        assertFalse(LivraisonClient.livraisonPrevue(false, ETAPES_PRESSING));
        assertFalse(LivraisonClient.livraisonPrevue(null, ETAPES_PRESSING));
        assertFalse(LivraisonClient.livraisonPrevue(true, ETAPES_SANS_LIVRAISON));
        assertFalse(LivraisonClient.livraisonPrevue(true, null));
    }

    // ═════════ Seul le client clôture ═════════

    @Test
    void quandLeClientAttendSaLivraisonSeulLeClientPeutCloturer() {
        assertTrue(LivraisonClient.clotureReserveeAuClient(true, "CLOTUREE"));
        assertTrue(LivraisonClient.clotureReserveeAuClient(true, " cloturee "), "casse et espaces ignorés");
        assertFalse(LivraisonClient.clotureReserveeAuClient(true, "livraison"), "avancer vers une étape métier reste libre");
        assertFalse(LivraisonClient.clotureReserveeAuClient(true, "ATTENTE_PAIEMENT"));
        assertFalse(LivraisonClient.clotureReserveeAuClient(true, null));
    }

    @Test
    void sansLivraisonDemandeeLaClotureResteCommeAvant() {
        assertFalse(LivraisonClient.clotureReserveeAuClient(false, "CLOTUREE"));
        assertFalse(LivraisonClient.clotureReserveeAuClient(null, "CLOTUREE"));
        assertNotNull(LivraisonClient.MESSAGE_CLOTURE_RESERVEE);
    }

    @Test
    void uneCommandeQuiPartEnLivraisonNeRetourneJamaisAuPaiement() {
        assertTrue(LivraisonClient.retourAuPaiementInterdit(true, "EN_COURS", "ATTENTE_PAIEMENT"));
        assertTrue(LivraisonClient.retourAuPaiementInterdit(true, " en_cours ", "attente_paiement"));
        assertFalse(LivraisonClient.retourAuPaiementInterdit(true, "EN_COURS", "LITIGE"), "le litige reste possible");
        assertFalse(LivraisonClient.retourAuPaiementInterdit(true, "CONFIRMEE", "ATTENTE_PAIEMENT"));
        assertFalse(LivraisonClient.retourAuPaiementInterdit(false, "EN_COURS", "ATTENTE_PAIEMENT"), "comme avant");
        assertFalse(LivraisonClient.retourAuPaiementInterdit(null, "EN_COURS", "ATTENTE_PAIEMENT"), "comme avant");
        assertFalse(LivraisonClient.retourAuPaiementInterdit(true, null, null));
        assertNotNull(LivraisonClient.MESSAGE_DEJA_PAYEE);
    }

    // ═════════ Les phrases ═════════

    private static Situation avantPaiement(boolean paye, Boolean demandee) {
        return new Situation("ATTENTE_PAIEMENT", paye, demandee, false, "AUCUNE", null);
    }

    private static Situation enLivraison(String statutMission, String agent) {
        return new Situation("EN_COURS", true, true, true, statutMission, agent);
    }

    @Test
    void avantLePaiementLePhraseDependDuChoix() {
        assertEquals("Avant de payer, dites-nous comment vous voulez recevoir votre commande.",
                LivraisonClient.message(avantPaiement(false, null), true));
        assertEquals("Le client n'a pas encore choisi entre la livraison à domicile et le retrait.",
                LivraisonClient.message(avantPaiement(false, null), false));
        assertEquals("Livraison à domicile choisie : elle aura lieu après votre paiement.",
                LivraisonClient.message(avantPaiement(false, true), true));
        assertEquals("Vous viendrez récupérer votre commande : pas de livraison.",
                LivraisonClient.message(avantPaiement(false, false), true));
        assertEquals("Le client viendra récupérer sa commande : pas de livraison.",
                LivraisonClient.message(avantPaiement(false, false), false));
    }

    @Test
    void enEspecesLaCommandeAttendLaConfirmationDuPrestataire() {
        assertTrue(LivraisonClient.message(avantPaiement(true, true), true).contains("confirmation du prestataire"));
        assertTrue(LivraisonClient.message(avantPaiement(true, true), false).contains("Confirmez le paiement"));
        assertNull(LivraisonClient.message(avantPaiement(true, false), false), "rien à dire au prestataire");
    }

    @Test
    void pendantLaLivraisonLaPhraseSuitLaMission() {
        assertEquals("Paiement reçu. Le prestataire va confier la livraison à un agent.",
                LivraisonClient.message(enLivraison("AUCUNE", null), true));
        assertEquals("Paiement reçu. Confiez la livraison à un agent.",
                LivraisonClient.message(enLivraison("AUCUNE", null), false));
        assertEquals("La livraison est confiée à Awa Sow. En attente de sa réponse.",
                LivraisonClient.message(enLivraison("EN_ATTENTE", "Awa Sow"), true));
        assertEquals("Awa Sow n'a pas encore répondu à la mission de livraison.",
                LivraisonClient.message(enLivraison("EN_ATTENTE", "Awa Sow"), false));
        assertEquals("Awa Sow a accepté la livraison de votre commande.",
                LivraisonClient.message(enLivraison("CONFIRMEE", "Awa Sow"), true));
        assertEquals("Awa Sow est en train de livrer votre commande.",
                LivraisonClient.message(enLivraison("EN_COURS", "Awa Sow"), true));
        assertEquals("L'agent a refusé la livraison : confiez-la à un autre agent.",
                LivraisonClient.message(enLivraison("REFUSEE", null), false));
    }

    @Test
    void quandLAgentATermineLeClientDoitVerifierEtConfirmer() {
        String client = LivraisonClient.message(enLivraison("TERMINEE", "Awa Sow"), true);
        assertTrue(client.startsWith("Awa Sow indique avoir remis votre commande."));
        assertTrue(client.contains("confirmez la réception"));
        String prestataire = LivraisonClient.message(enLivraison("TERMINEE", "Awa Sow"), false);
        assertTrue(prestataire.contains("confirmé la réception"), "le prestataire sait qu'il attend le client");
    }

    @Test
    void sansNomLAgentEstSimplementLAgent() {
        assertTrue(LivraisonClient.message(enLivraison("CONFIRMEE", " "), true).startsWith("L'agent a accepté"));
    }

    @Test
    void apresLaClotureOuHorsPaiementIlNYARienADire() {
        assertNull(LivraisonClient.message(new Situation("CLOTUREE", true, true, false, "TERMINEE", "Awa"), true));
        assertNull(LivraisonClient.message(new Situation("EN_COURS", false, null, false, "AUCUNE", null), true));
        assertNull(LivraisonClient.message(null, true));
    }

    // ═════════ Les valeurs de départ du pressing ═════════

    @Test
    void ceQueLAgentTermineEstAnnonceAuClientQuiDoitVerifier() {
        JsonNode livre = livraison(parse(MissionDefauts.PRESSING)).path("etapes").get(4);
        assertEquals("LIVRE", livre.path("code").asText());
        assertEquals("CLIENT", livre.path("notifie").asText());
        assertTrue(livre.path("message").asText().contains("confirmez la réception"));
        assertTrue(livre.path("preuveObligatoire").asBoolean(), "la photo de la remise reste obligatoire");
    }

    /** L'ancienne version de départ du pressing, reconstruite en retirant ce que cette livraison a ajouté. */
    private static String anciennePressing() {
        JsonNode racine = parse(MissionDefauts.PRESSING);
        ObjectNode liv = livraison(racine);
        liv.remove("optionClient");
        liv.remove("questionClient");
        liv.remove("reponseOui");
        liv.remove("reponseNon");
        ObjectNode livre = (ObjectNode) liv.path("etapes").get(4);
        livre.put("notifie", "PRESTATAIRE");
        livre.put("message", "La commande a été remise au client.");
        return racine.toString();   // une seule ligne : la mise en page n'a pas d'importance
    }

    @Test
    void uneConfigurationDuPressingJamaisModifieeEstMiseAJourAuDemarrage() {
        assertEquals(MissionDefauts.PRESSING, MissionDefauts.aCompleter("pressing", anciennePressing()));
        assertEquals(MissionDefauts.PRESSING, MissionDefauts.aCompleter(" PRESSING ", anciennePressing()));
    }

    @Test
    void uneConfigurationModifieeParLAdminNEstJamaisTouchee() {
        ObjectNode racine = (ObjectNode) parse(anciennePressing());
        ((ObjectNode) racine.path("missions").get(0)).put("libelle", "Ramassage chez vous");
        assertNull(MissionDefauts.aCompleter("pressing", racine.toString()));
        assertNull(MissionDefauts.aCompleter("pressing", MissionDefauts.PRESSING), "déjà à jour : rien à écrire");
        assertNull(MissionDefauts.aCompleter("pressing", "{\"missions\":[]}"));
        assertNull(MissionDefauts.aCompleter("pressing", "pas du json"));
    }

    @Test
    void laMiseAJourNeTouchePasLesAutresServices() {
        assertNull(MissionDefauts.aCompleter("reparation", anciennePressing()));
        assertNull(MissionDefauts.aCompleter("soins", anciennePressing()));
        assertNull(MissionDefauts.aCompleter("jardinage", anciennePressing()));
    }

    // ── Petits outils ───────────────────────────────────────────

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static JsonNode parse(String json) {
        try {
            return MAPPER.readTree(json);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static ObjectNode livraison(JsonNode racine) {
        ArrayNode missions = (ArrayNode) racine.path("missions");
        for (JsonNode m : missions) {
            if ("LIVRAISON".equals(m.path("code").asText())) {
                return (ObjectNode) m;
            }
        }
        throw new IllegalStateException("pas de mission LIVRAISON");
    }
}