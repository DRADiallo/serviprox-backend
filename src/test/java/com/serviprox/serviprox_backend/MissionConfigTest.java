package com.serviprox.serviprox_backend;

import com.serviprox.serviprox_backend.config.MissionDefauts;
import com.serviprox.serviprox_backend.service.MissionConfig;
import com.serviprox.serviprox_backend.service.MissionConfig.Etape;
import com.serviprox.serviprox_backend.service.MissionConfig.TypeMission;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Couche 2 « missionsAgent » telle que le serveur la lit : tolérante (jamais d'exception),
 * stricte sur ce qui protège la base, et NEUTRE quand elle ne dit rien.
 * Aucune base, aucun Spring.
 */
class MissionConfigTest {

    private static MissionConfig cfg(String json) {
        return MissionConfig.depuisJson(json);
    }

    private static TypeMission premier(String json) {
        MissionConfig c = cfg(json);
        assertFalse(c.estVide(), "la configuration devrait contenir une mission");
        return c.types().get(0);
    }

    // ── Configuration absente ou abîmée ─────────────────────────

    @Test
    void absenteVideOuIllisibleDonneAucuneMission() {
        assertTrue(cfg(null).estVide());
        assertTrue(cfg("").estVide());
        assertTrue(cfg("   ").estVide());
        assertTrue(cfg("pas du json").estVide());
        assertTrue(cfg("{").estVide());
        assertTrue(cfg("42").estVide());
        assertTrue(cfg("\"texte\"").estVide());
        assertTrue(cfg("null").estVide());
        assertTrue(MissionConfig.parDefaut().estVide());
    }

    @Test
    void objetSansMissionsOuMissionsPasUneListe() {
        assertTrue(cfg("{}").estVide());
        assertTrue(cfg("{\"missions\": 3}").estVide());
        assertTrue(cfg("{\"missions\": {\"code\": \"A\"}}").estVide());
        assertTrue(cfg("{\"missions\": []}").estVide());
    }

    @Test
    void uneListeNueAEgalementEteAcceptee() {
        MissionConfig c = cfg("[{\"code\":\"A\",\"etapes\":[{\"code\":\"X\"}]}]");
        assertEquals(1, c.types().size());
        assertEquals("A", c.types().get(0).code());
    }

    // ── Éléments invalides ignorés un par un ────────────────────

    @Test
    void missionSansEtapeOuSansCodeEstIgnoree() {
        MissionConfig c = cfg("{\"missions\":["
                + "{\"code\":\"VIDE\",\"etapes\":[]},"
                + "{\"code\":\"SANS_LISTE\"},"
                + "{\"code\":\"ETAPES_TEXTE\",\"etapes\":\"oops\"},"
                + "{\"etapes\":[{\"code\":\"X\"}]},"
                + "{\"code\":\"   \",\"etapes\":[{\"code\":\"X\"}]},"
                + "{\"code\":\"OK\",\"etapes\":[{\"code\":\"X\"}]}]}");
        assertEquals(1, c.types().size());
        assertEquals("OK", c.types().get(0).code());
    }

    @Test
    void elementsQuiNeSontPasDesObjetsSontIgnores() {
        MissionConfig c = cfg("{\"missions\":[1,\"a\",null,[],"
                + "{\"code\":\"OK\",\"etapes\":[7,\"b\",null,{\"code\":\"X\"}]}]}");
        assertEquals(1, c.types().size());
        assertEquals(1, c.types().get(0).etapes().size());
        assertEquals("X", c.types().get(0).etapes().get(0).code());
    }

    @Test
    void etapeSansCodeIgnoreeEtDoublonsIgnores() {
        TypeMission t = premier("{\"missions\":[{\"code\":\"M\",\"etapes\":["
                + "{\"libelle\":\"sans code\"},{\"code\":\"A\",\"libelle\":\"première\"},"
                + "{\"code\":\"a\",\"libelle\":\"doublon\"},{\"code\":\"B\"}]}]}");
        assertEquals(2, t.etapes().size());
        assertEquals("première", t.etapes().get(0).libelle());
        assertEquals("B", t.etapes().get(1).code());
    }

    @Test
    void doublonDeMissionLaPremiereGagne() {
        MissionConfig c = cfg("{\"missions\":["
                + "{\"code\":\"M\",\"libelle\":\"un\",\"etapes\":[{\"code\":\"X\"}]},"
                + "{\"code\":\"m\",\"libelle\":\"deux\",\"etapes\":[{\"code\":\"X\"}]}]}");
        assertEquals(1, c.types().size());
        assertEquals("un", c.types().get(0).libelle());
    }

    @Test
    void limitesDeNombreDeMissionsEtDEtapes() {
        StringBuilder missions = new StringBuilder("{\"missions\":[");
        for (int i = 0; i < 20; i++) {
            if (i > 0) missions.append(',');
            missions.append("{\"code\":\"M").append(i).append("\",\"etapes\":[{\"code\":\"X\"}]}");
        }
        assertEquals(12, cfg(missions.append("]}").toString()).types().size());

        StringBuilder etapes = new StringBuilder("{\"missions\":[{\"code\":\"M\",\"etapes\":[");
        for (int i = 0; i < 20; i++) {
            if (i > 0) etapes.append(',');
            etapes.append("{\"code\":\"E").append(i).append("\"}");
        }
        assertEquals(12, premier(etapes.append("]}]}").toString()).etapes().size());
    }

    // ── Nettoyage des champs ────────────────────────────────────

    @Test
    void lesCodesSontNormalisesSansAccentEnMajusculesAvecSousTiret() {
        TypeMission t = premier("{\"missions\":[{\"code\":\"Prise en charge\",\"etapes\":["
                + "{\"code\":\"Récupéré\"},{\"code\":\"  a-b  \"},{\"code\":\"en route / atelier\"}]}]}");
        assertEquals("PRISE_EN_CHARGE", t.code());
        assertEquals("RECUPERE", t.etapes().get(0).code());
        assertEquals("A_B", t.etapes().get(1).code());
        assertEquals("EN_ROUTE_ATELIER", t.etapes().get(2).code());
    }

    @Test
    void libelleParDefautVientDuCode() {
        TypeMission t = premier("{\"missions\":[{\"code\":\"INTERVENTION_SITE\",\"etapes\":["
                + "{\"code\":\"EN_ROUTE_ATELIER\"}]}]}");
        assertEquals("Intervention site", t.libelle());
        assertEquals("En route atelier", t.etapes().get(0).libelle());
    }

    @Test
    void libellesTropLongsSontTronquesEtLeVideRetombeSurLeDefaut() {
        String long120 = "x".repeat(120);
        TypeMission t = premier("{\"missions\":[{\"code\":\"M\",\"libelle\":\"" + long120 + "\",\"etapes\":["
                + "{\"code\":\"E\",\"libelle\":\"   \"}]}]}");
        assertEquals(100, t.libelle().length());
        assertEquals("E", t.etapes().get(0).libelle());
    }

    @Test
    void consignesTronqueesAQuatreCentsCaracteres() {
        String long500 = "y".repeat(500);
        TypeMission t = premier("{\"missions\":[{\"code\":\"M\",\"consignes\":\"" + long500
                + "\",\"etapes\":[{\"code\":\"E\"}]}]}");
        assertEquals(400, t.consignes().length());
    }

    @Test
    void consignesEtEtapeCommandeVidesDonnentNull() {
        TypeMission t = premier("{\"missions\":[{\"code\":\"M\",\"consignes\":\"  \",\"etapeCommande\":\"\","
                + "\"etapes\":[{\"code\":\"E\"}]}]}");
        assertNull(t.consignes());
        assertNull(t.etapeCommande());
    }

    @Test
    void etapeCommandeEstGardeeTelleQuelle() {
        TypeMission t = premier("{\"missions\":[{\"code\":\"M\",\"etapeCommande\":\" collecte \","
                + "\"etapes\":[{\"code\":\"E\"}]}]}");
        assertEquals("collecte", t.etapeCommande());
    }

    @Test
    void ciblesEtNotifiesValidesSeulement() {
        TypeMission t = premier("{\"missions\":[{\"code\":\"M\",\"etapes\":["
                + "{\"code\":\"A\",\"cible\":\"client\",\"notifie\":\"prestataire\"},"
                + "{\"code\":\"B\",\"cible\":\"LUNE\",\"notifie\":\"MARS\"},"
                + "{\"code\":\"C\"},"
                + "{\"code\":\"D\",\"cible\":12,\"notifie\":[\"CLIENT\"]}]}]}");
        assertEquals("CLIENT", t.etapes().get(0).cible());
        assertEquals("PRESTATAIRE", t.etapes().get(0).notifie());
        assertNull(t.etapes().get(1).cible());
        assertNull(t.etapes().get(1).notifie());
        assertNull(t.etapes().get(2).cible());
        assertNull(t.etapes().get(3).cible());
        assertNull(t.etapes().get(3).notifie());
    }

    @Test
    void preuveInconnueEstIgnoreeEtNePeutPasEtreObligatoire() {
        TypeMission t = premier("{\"missions\":[{\"code\":\"M\",\"etapes\":["
                + "{\"code\":\"A\",\"preuve\":\"collecte_client\",\"preuveObligatoire\":true},"
                + "{\"code\":\"B\",\"preuve\":\"HOLOGRAMME\",\"preuveObligatoire\":true},"
                + "{\"code\":\"C\",\"preuveObligatoire\":true},"
                + "{\"code\":\"D\",\"preuve\":\"PHOTO\"}]}]}");
        Etape a = t.etapes().get(0);
        assertEquals("COLLECTE_CLIENT", a.preuve());
        assertTrue(a.preuveObligatoire());
        Etape b = t.etapes().get(1);
        assertNull(b.preuve());
        assertFalse(b.preuveObligatoire());
        assertFalse(t.etapes().get(2).preuveObligatoire());
        Etape d = t.etapes().get(3);
        assertEquals("PHOTO", d.preuve());
        assertFalse(d.preuveObligatoire());
    }

    @Test
    void indicateursAbsentsValentFaux() {
        Etape e = premier("{\"missions\":[{\"code\":\"M\",\"etapes\":[{\"code\":\"E\"}]}]}").etapes().get(0);
        assertFalse(e.arrivee());
        assertFalse(e.chrono());
        assertFalse(e.preuveObligatoire());
        assertNull(e.message());
    }

    @Test
    void indicateursPresentsSontLus() {
        Etape e = premier("{\"missions\":[{\"code\":\"M\",\"etapes\":["
                + "{\"code\":\"E\",\"arrivee\":true,\"chrono\":true,\"message\":\"Bonjour\"}]}]}").etapes().get(0);
        assertTrue(e.arrivee());
        assertTrue(e.chrono());
        assertEquals("Bonjour", e.message());
    }

    @Test
    void clesDApparenceValidesEnMinusculesSinonNull() {
        TypeMission t = premier("{\"missions\":[{\"code\":\"M\",\"icone\":\"Domicile\",\"couleur\":\"bad key!\","
                + "\"etapes\":[{\"code\":\"E\"}]}]}");
        assertEquals("domicile", t.icone());
        assertNull(t.couleur());
        TypeMission trop = premier("{\"missions\":[{\"code\":\"M\",\"icone\":\"" + "z".repeat(31)
                + "\",\"etapes\":[{\"code\":\"E\"}]}]}");
        assertNull(trop.icone());
    }

    // ── Recherche d'un type ─────────────────────────────────────

    @Test
    void rechercheDUnTypeIgnoreLaCasseEtLesEspaces() {
        MissionConfig c = cfg(MissionDefauts.PRESSING);
        assertTrue(c.type("collecte").isPresent());
        assertTrue(c.type("  COLLECTE ").isPresent());
        assertTrue(c.type("Livraison").isPresent());
        assertTrue(c.type("inconnue").isEmpty());
        assertTrue(c.type(null).isEmpty());
    }

    @Test
    void indexDeUneEtape() {
        TypeMission t = cfg(MissionDefauts.PRESSING).type("COLLECTE").get();
        assertEquals(0, t.indexDe("EN_ROUTE"));
        assertEquals(0, t.indexDe("en_route"));
        assertEquals(2, t.indexDe(" RECUPERE "));
        assertEquals(-1, t.indexDe("AUCUNE"));
        assertEquals(-1, t.indexDe(null));
    }

    // ── Mission neutre ──────────────────────────────────────────

    @Test
    void codeNonConfigureDonneUneMissionNeutre() {
        TypeMission t = cfg(MissionDefauts.PRESSING).typeOuNeutre("DEPANNAGE");
        assertEquals("DEPANNAGE", t.code());
        assertEquals("Depannage", t.libelle());
        assertEquals(3, t.etapes().size());
        assertEquals("EN_ROUTE", t.etapes().get(0).code());
        assertEquals("SUR_PLACE", t.etapes().get(1).code());
        assertTrue(t.etapes().get(1).arrivee());
        assertEquals("TERMINE", t.etapes().get(2).code());
        for (Etape e : t.etapes()) {
            assertEquals("CLIENT", e.cible());
            assertFalse(e.preuveObligatoire(), "la mission neutre n'exige aucune preuve");
        }
    }

    @Test
    void missionNeutreSansCodeOuConfigurationVide() {
        assertEquals("MISSION", MissionConfig.neutre(null).code());
        assertEquals("MISSION", MissionConfig.neutre("  ").code());
        assertEquals("X_Y", MissionConfig.parDefaut().typeOuNeutre("x y").code());
        assertEquals(3, MissionConfig.parDefaut().typeOuNeutre(null).etapes().size());
    }

    @Test
    void leTypeConfigureEstPrefereAuNeutre() {
        TypeMission t = cfg(MissionDefauts.PRESSING).typeOuNeutre("collecte");
        assertEquals("COLLECTE", t.code());
        assertEquals(5, t.etapes().size());
    }

    // ── Valeurs d'amorçage des trois services ───────────────────

    private static void verifierAmorcage(String json, int nbMissions, String... etapesCommande) {
        MissionConfig c = cfg(json);
        assertEquals(nbMissions, c.types().size());
        Set<String> codes = new HashSet<>();
        for (TypeMission t : c.types()) {
            assertTrue(codes.add(t.code()), "code de mission en double : " + t.code());
            assertNotNull(t.libelle());
            assertNotNull(t.icone(), t.code() + " sans icône");
            assertNotNull(t.couleur(), t.code() + " sans couleur");
            assertNotNull(t.consignes(), t.code() + " sans consignes");
            assertTrue(t.etapes().size() >= 3, t.code() + " devrait avoir au moins 3 étapes");
            Set<String> etapes = new HashSet<>();
            for (Etape e : t.etapes()) {
                assertTrue(etapes.add(e.code()), "étape en double : " + e.code());
                assertNotNull(e.cible(), t.code() + "/" + e.code() + " sans cible");
                if (e.preuveObligatoire()) {
                    assertNotNull(e.preuve());
                }
            }
            // la dernière étape prévient quelqu'un : le prestataire doit savoir que c'est fini
            // (sauf mission dont la fin est déjà annoncée par l'étape précédente)
            boolean quelquUnPrevenu = false;
            for (Etape e : t.etapes()) {
                if (e.notifie() != null) quelquUnPrevenu = true;
            }
            assertTrue(quelquUnPrevenu, t.code() + " ne prévient personne");
        }
        Set<String> attendues = new HashSet<>(java.util.List.of(etapesCommande));
        Set<String> trouvees = new HashSet<>();
        for (TypeMission t : c.types()) {
            if (t.etapeCommande() != null) trouvees.add(t.etapeCommande());
        }
        assertEquals(attendues, trouvees);
    }

    @Test
    void amorcagePressing() {
        verifierAmorcage(MissionDefauts.PRESSING, 2, "collecte", "livraison");
        TypeMission collecte = cfg(MissionDefauts.PRESSING).type("COLLECTE").get();
        assertEquals("EN_ROUTE", collecte.etapes().get(0).code());
        assertEquals("CLIENT", collecte.etapes().get(0).cible());
        assertEquals("PRESTATAIRE", collecte.etapes().get(4).cible());
        assertTrue(collecte.etapes().get(2).preuveObligatoire());
        assertEquals("COLLECTE_CLIENT", collecte.etapes().get(2).preuve());
        TypeMission livraison = cfg(MissionDefauts.PRESSING).type("LIVRAISON").get();
        assertEquals("PRESTATAIRE", livraison.etapes().get(0).cible());
        assertEquals("CLIENT", livraison.etapes().get(4).cible());
        assertEquals("LIVRAISON_CLIENT", livraison.etapes().get(4).preuve());
        assertTrue(livraison.etapes().get(4).preuveObligatoire(), "la remise au client exige la photo");
    }

    @Test
    void amorcageReparation() {
        // la restitution est rattachee a l'etape « livraison » (retour de l'appareil, apres le paiement : 24/12)
        verifierAmorcage(MissionDefauts.REPARATION, 3, "diagnostic", "reparation", "livraison");
        MissionConfig c = cfg(MissionDefauts.REPARATION);
        assertTrue(c.type("PRISE_EN_CHARGE").isPresent());
        assertTrue(c.type("INTERVENTION_SITE").isPresent());
        assertTrue(c.type("RESTITUTION").isPresent());
        TypeMission site = c.type("INTERVENTION_SITE").get();
        assertTrue(site.etapes().get(2).chrono(), "la durée de l'intervention est mesurée");
        assertEquals("APRES_INTERVENTION", site.etapes().get(3).preuve());
    }

    @Test
    void amorcageSoins() {
        verifierAmorcage(MissionDefauts.SOINS, 1, "intervention");
        TypeMission t = cfg(MissionDefauts.SOINS).type("INTERVENTION_DOMICILE").get();
        assertTrue(t.etapes().get(2).chrono(), "la durée de la prestation est mesurée");
        for (Etape e : t.etapes()) {
            assertEquals("CLIENT", e.cible(), "l'intervenant reste chez le client");
            assertFalse(e.preuveObligatoire(), "les soins n'exigent pas de photo (exigePreuve=false)");
        }
    }

    @Test
    void lesAmorcagesAvecLeMemeVocabulaireNeSontPasDuCodeDifferent() {
        // Même mécanisme, trois vocabulaires : la lecture est identique pour les trois services.
        assertEquals(2, cfg(MissionDefauts.PRESSING).types().size());
        assertEquals(3, cfg(MissionDefauts.REPARATION).types().size());
        assertEquals(1, cfg(MissionDefauts.SOINS).types().size());
    }

    @Test
    void aCompleterNeToucheJamaisUneValeurExistante() {
        assertNotNull(MissionDefauts.aCompleter("pressing", null));
        assertNotNull(MissionDefauts.aCompleter("PRESSING", ""));
        assertNotNull(MissionDefauts.aCompleter("  Pressing ", "   "));
        assertNotNull(MissionDefauts.aCompleter("reparation", null));
        assertNotNull(MissionDefauts.aCompleter("soins", null));
        assertNull(MissionDefauts.aCompleter("pressing", "{\"missions\":[]}"));
        assertNull(MissionDefauts.aCompleter("soins", "x"));
    }

    @Test
    void aCompleterIgnoreLesServicesInconnus() {
        assertNull(MissionDefauts.aCompleter("jardinage", null));
        assertNull(MissionDefauts.aCompleter("", null));
        assertNull(MissionDefauts.aCompleter(null, null));
        assertEquals(MissionDefauts.PRESSING, MissionDefauts.aCompleter("pressing", null));
        assertEquals(MissionDefauts.REPARATION, MissionDefauts.aCompleter("reparation", ""));
        assertEquals(MissionDefauts.SOINS, MissionDefauts.aCompleter("soins", null));
    }
}