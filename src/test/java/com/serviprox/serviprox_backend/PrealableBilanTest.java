package com.serviprox.serviprox_backend;

import com.serviprox.serviprox_backend.config.GardeBilan;
import com.serviprox.serviprox_backend.config.MissionDefauts;
import com.serviprox.serviprox_backend.service.MissionConfig;
import com.serviprox.serviprox_backend.service.MissionConfig.TypeMission;
import com.serviprox.serviprox_backend.service.PrealableBilan;
import com.serviprox.serviprox_backend.service.PrealableBilan.Etat;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * « Une mission doit être terminée avant le bilan » : la règle vient de la configuration du service,
 * jamais du code. Aucune base, aucun Spring.
 */
class PrealableBilanTest {

    private static final Long TRENTE_SEPT = 37L;

    private static MissionConfig pressing() {
        return MissionConfig.depuisJson(MissionDefauts.PRESSING);
    }

    private static TypeMission collecte() {
        return PrealableBilan.typeRequis(pressing(), "Collecte domicile").orElseThrow();
    }

    // ── Quelle mission, pour quel mode de dépôt ─────────────────

    @Test
    void laCollecteADomicileDuPressingPrecedeLeBilan() {
        assertEquals("COLLECTE", collecte().code());
    }

    @Test
    void lEcritureDuModeImportePeu() {
        for (String mode : List.of("Collecte domicile", "COLLECTE_DOMICILE", "collecte-domicile",
                "  collecte   domicile ", "Collecte à domicile", "COLLECTE À DOMICILE")) {
            assertTrue(PrealableBilan.typeRequis(pressing(), mode).isPresent(), "mode non reconnu : " + mode);
        }
    }

    @Test
    void leDepotALAtelierNExigeRien() {
        for (String mode : List.of("Dépôt atelier", "Dépôt atelier (livraison)", "DEPOT_MAGASIN", "Point relais")) {
            assertTrue(PrealableBilan.typeRequis(pressing(), mode).isEmpty(), "mode à tort exigé : " + mode);
        }
    }

    @Test
    void sansModeOnNExigeRien() {
        assertTrue(PrealableBilan.typeRequis(pressing(), null).isEmpty());
        assertTrue(PrealableBilan.typeRequis(pressing(), "").isEmpty());
        assertTrue(PrealableBilan.typeRequis(pressing(), "   ").isEmpty());
        assertTrue(PrealableBilan.typeRequis(pressing(), "---").isEmpty());
    }

    @Test
    void laLivraisonNeBloquePasLeBilan() {
        TypeMission livraison = pressing().type("LIVRAISON").orElseThrow();
        assertFalse(livraison.avantBilan());
        assertTrue(livraison.modesDepot().isEmpty());
    }

    @Test
    void laReparationPrecedeLeDiagnosticParLaPriseEnCharge() {
        MissionConfig reparation = MissionConfig.depuisJson(MissionDefauts.REPARATION);
        assertEquals("PRISE_EN_CHARGE", PrealableBilan.typeRequis(reparation, "Collecte domicile").orElseThrow().code());
        assertTrue(PrealableBilan.typeRequis(reparation, "Dépôt atelier").isEmpty());
    }

    @Test
    void lesSoinsNOntAucunPrealable() {
        MissionConfig soins = MissionConfig.depuisJson(MissionDefauts.SOINS);
        assertTrue(PrealableBilan.typeRequis(soins, "Collecte domicile").isEmpty());
        assertTrue(PrealableBilan.typeRequis(soins, "Intervention à domicile").isEmpty());
    }

    // ── La règle est une donnée de configuration ─────────────────

    @Test
    void sansReglageDansLaConfigurationRienNEstExige() {
        String json = """
                { "missions": [ { "code": "COLLECTE",
                    "etapes": [ { "code": "EN_ROUTE" }, { "code": "TERMINE" } ] } ] }
                """;
        assertTrue(PrealableBilan.typeRequis(MissionConfig.depuisJson(json), "Collecte domicile").isEmpty());
    }

    @Test
    void desModesSansAvantBilanNExigentRien() {
        String json = """
                { "missions": [ { "code": "COLLECTE", "avantBilan": false, "modesDepot": ["Collecte domicile"],
                    "etapes": [ { "code": "EN_ROUTE" }, { "code": "TERMINE" } ] } ] }
                """;
        MissionConfig config = MissionConfig.depuisJson(json);
        assertFalse(config.type("COLLECTE").orElseThrow().avantBilan());
        assertTrue(PrealableBilan.typeRequis(config, "Collecte domicile").isEmpty(),
                "les modes ne suffisent pas : « avantBilan » doit être vrai");
    }

    @Test
    void avantBilanSansModesNExigeRien() {
        String json = """
                { "missions": [ { "code": "COLLECTE", "avantBilan": true,
                    "etapes": [ { "code": "EN_ROUTE" }, { "code": "TERMINE" } ] } ] }
                """;
        MissionConfig config = MissionConfig.depuisJson(json);
        assertTrue(config.type("COLLECTE").orElseThrow().avantBilan());
        assertTrue(PrealableBilan.typeRequis(config, "Collecte domicile").isEmpty(),
                "sans mode listé, la règle ne s'applique à aucune commande (jamais de blocage général)");
    }

    @Test
    void unAutreServiceChoisitSesPropresModes() {
        String json = """
                { "missions": [ { "code": "RAMASSAGE", "libelle": "Ramassage du linge",
                    "avantBilan": true, "modesDepot": ["Ramassage à domicile"],
                    "etapes": [ { "code": "EN_ROUTE" }, { "code": "TERMINE" } ] } ] }
                """;
        MissionConfig config = MissionConfig.depuisJson(json);
        assertEquals("RAMASSAGE", PrealableBilan.typeRequis(config, "RAMASSAGE_A_DOMICILE").orElseThrow().code());
        assertTrue(PrealableBilan.typeRequis(config, "Collecte domicile").isEmpty());
    }

    @Test
    void configurationAbsenteOuIllisible() {
        assertTrue(PrealableBilan.typeRequis(null, "Collecte domicile").isEmpty());
        assertTrue(PrealableBilan.typeRequis(MissionConfig.depuisJson(null), "Collecte domicile").isEmpty());
        assertTrue(PrealableBilan.typeRequis(MissionConfig.depuisJson(""), "Collecte domicile").isEmpty());
        assertTrue(PrealableBilan.typeRequis(MissionConfig.depuisJson("pas du json {"), "Collecte domicile").isEmpty());
    }

    @Test
    void lectureTolerante() {
        String json = """
                { "missions": [ { "code": "COLLECTE", "avantBilan": "oui",
                    "modesDepot": [ "Collecte domicile", "collecte domicile", 42, null, {"a": 1}, ["x"], "  ", "A", "B", "C",
                                    "D", "E", "F", "G", "H", "I", "J", "K" ],
                    "etapes": [ { "code": "EN_ROUTE" }, { "code": "TERMINE" } ] } ] }
                """;
        TypeMission t = MissionConfig.depuisJson(json).type("COLLECTE").orElseThrow();
        assertFalse(t.avantBilan(), "« oui » n'est pas un booléen : la règle reste éteinte");
        assertTrue(t.modesDepot().size() <= 10, "au plus 10 modes");
        assertTrue(t.modesDepot().contains("Collecte domicile"));
        assertFalse(t.modesDepot().contains("  "));
        assertFalse(t.modesDepot().contains("null"));
    }

    @Test
    void lAncienneFormeDuConstructeurResteValable() {
        TypeMission neutre = MissionConfig.neutre("RAMASSAGE");
        assertFalse(neutre.avantBilan());
        assertTrue(neutre.modesDepot().isEmpty());
    }

    // ── Où en est la mission ─────────────────────────────────────

    @Test
    void aucuneMissionConfieeBloqueEtDitQuoiFaire() {
        Etat e = PrealableBilan.evaluer(collecte(), null, null, true);
        assertTrue(e.requis());
        assertTrue(e.bloque());
        assertEquals("AUCUNE", e.statut());
        assertEquals("COLLECTE", e.code());
        assertTrue(e.message().contains("Collecte chez le client"));
        assertTrue(e.message().startsWith("Confiez"));
    }

    @Test
    void tantQueLaMissionNEstPasTermineeLeBilanAttend() {
        for (String statut : List.of("EN_ATTENTE", "CONFIRMEE", "EN_COURS", "REFUSEE", "INCONNU")) {
            Etat e = PrealableBilan.evaluer(collecte(), statut, "Moussa Diallo", true);
            assertTrue(e.bloque(), "devrait bloquer à " + statut);
            assertEquals(statut, e.statut());
        }
    }

    @Test
    void uneFoisTermineeLeBilanEstLibre() {
        Etat e = PrealableBilan.evaluer(collecte(), "TERMINEE", "Moussa Diallo", true);
        assertTrue(e.requis());
        assertFalse(e.bloque());
        assertTrue(e.message().contains("vous pouvez établir le bilan"));
        assertEquals("Moussa Diallo", e.nomAgent());
    }

    @Test
    void leStatutEstLuSansSoucisDeCasseNiDEspaces() {
        assertFalse(PrealableBilan.evaluer(collecte(), "  terminee ", "Moussa", true).bloque());
        assertTrue(PrealableBilan.evaluer(collecte(), " en_cours", "Moussa", true).bloque());
    }

    @Test
    void uneMissionRefuseeInviteAEnChoisirUneAutre() {
        Etat e = PrealableBilan.evaluer(collecte(), "REFUSEE", "Moussa Diallo", true);
        assertTrue(e.bloque());
        assertTrue(e.message().startsWith("Moussa Diallo a refusé"));
        assertTrue(e.message().contains("autre agent"));
    }

    @Test
    void sansNomLeMessageDitLAgent() {
        Etat e = PrealableBilan.evaluer(collecte(), "REFUSEE", " ", true);
        assertTrue(e.message().startsWith("L'agent a refusé"));
        assertNull(e.nomAgent());
        assertTrue(PrealableBilan.evaluer(collecte(), "EN_ATTENTE", null, true).message().contains("l'agent"));
    }

    @Test
    void uneCommandeDejaConfirmeeNEstJamaisBloquee() {
        Etat e = PrealableBilan.evaluer(collecte(), "EN_COURS", "Moussa", false);
        assertTrue(e.requis());
        assertFalse(e.bloque());
    }

    @Test
    void sansPrealableLeBilanEstLibre() {
        Etat e = PrealableBilan.evaluer(null, "EN_COURS", "Moussa", true);
        assertFalse(e.requis());
        assertFalse(e.bloque());
        assertNull(e.message());
    }

    // ── Garde-fou : quelles requêtes sont surveillées ────────────

    @Test
    void lesTroisCheminsQuiQuittentL_etatCreeSontSurveilles() {
        assertEquals(TRENTE_SEPT, GardeBilan.commandeVisee("PUT", "/api/commande/37/avancer", null));
        assertEquals(TRENTE_SEPT, GardeBilan.commandeVisee("PUT", "/api/commande/37/fixer-prix", null));
        assertEquals(TRENTE_SEPT, GardeBilan.commandeVisee("put", "/api/commande/37/statut", "CONFIRMEE"));
        assertEquals(TRENTE_SEPT, GardeBilan.commandeVisee("PUT", "/api/commande/37/statut", " confirmee "));
        assertEquals(TRENTE_SEPT, GardeBilan.commandeVisee("PUT", "/api/commande/37/avancer/", null));
        assertEquals(TRENTE_SEPT, GardeBilan.commandeVisee("PUT", "/serviprox/api/commande/37/avancer", null));
    }

    @Test
    void annulerOuOuvrirUnLitigeResteToujoursPossible() {
        assertNull(GardeBilan.commandeVisee("PUT", "/api/commande/37/statut", "ANNULEE"));
        assertNull(GardeBilan.commandeVisee("PUT", "/api/commande/37/statut", "LITIGE"));
        assertNull(GardeBilan.commandeVisee("PUT", "/api/commande/37/statut", null));
        assertNull(GardeBilan.commandeVisee("PUT", "/api/commande/37/annuler", null));
    }

    @Test
    void lesLecturesEtLesAutresRoutesNeSontPasSurveillees() {
        assertNull(GardeBilan.commandeVisee("GET", "/api/commande/37/avancer", null));
        assertNull(GardeBilan.commandeVisee("POST", "/api/commande/37/avancer", null));
        assertNull(GardeBilan.commandeVisee("PUT", "/api/commande/37", null));
        assertNull(GardeBilan.commandeVisee("PUT", "/api/commande/abc/avancer", null));
        assertNull(GardeBilan.commandeVisee("PUT", "/api/commande/37/accepter-prix", null));
        assertNull(GardeBilan.commandeVisee("PUT", "/api/commande/37/avancer-etape", null));
        assertNull(GardeBilan.commandeVisee("PUT", "/api/mission-agent/commande/37/assigner", null));
        assertNull(GardeBilan.commandeVisee(null, "/api/commande/37/avancer", null));
        assertNull(GardeBilan.commandeVisee("PUT", null, null));
    }
}