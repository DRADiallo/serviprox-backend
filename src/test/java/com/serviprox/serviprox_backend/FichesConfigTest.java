package com.serviprox.serviprox_backend;

import com.serviprox.serviprox_backend.config.FichesDefauts;
import com.serviprox.serviprox_backend.service.FichesConfig;
import com.serviprox.serviprox_backend.service.FichesConfig.Agenda;
import com.serviprox.serviprox_backend.service.FichesConfig.Champ;
import com.serviprox.serviprox_backend.service.FichesConfig.Creneau;
import com.serviprox.serviprox_backend.service.FichesConfig.Fiche;
import com.serviprox.serviprox_backend.service.FichesConfig.Situation;
import com.serviprox.serviprox_backend.service.FichesConfig.Type;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Couche 2 « fichesEtapes » telle que le serveur la lit : tolérante (jamais d'exception), stricte sur
 * ce qui protège la base, et NEUTRE quand elle ne dit rien. Aucune base, aucun Spring.
 */
class FichesConfigTest {

    private static final LocalDate AUJOURDHUI = LocalDate.of(2026, 12, 14);

    // ── Outils ──────────────────────────────────────────────────

    private static FichesConfig cfg(String json) {
        return FichesConfig.depuisJson(json);
    }

    /** Une fiche « A » du client, à la commande, avec les champs donnés (JSON de chaque champ). */
    private static String avecChamps(String... champs) {
        return "{\"fiches\":[{\"code\":\"A\",\"etape\":\"CREE\",\"acteur\":\"CLIENT\",\"champs\":["
                + String.join(",", champs) + "]}]}";
    }

    private static Fiche fiche(String... champs) {
        FichesConfig c = cfg(avecChamps(champs));
        assertFalse(c.estVide(), "la fiche devrait être lue");
        return c.fiches().get(0);
    }

    private static Fiche premiere(String json) {
        FichesConfig c = cfg(json);
        assertFalse(c.estVide(), "la configuration devrait contenir une fiche");
        return c.fiches().get(0);
    }

    private static Map<String, Object> v(Object... clesEtValeurs) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < clesEtValeurs.length; i += 2) {
            m.put((String) clesEtValeurs[i], clesEtValeurs[i + 1]);
        }
        return m;
    }

    /** Le message d'erreur de la validation, ou null si la saisie est acceptée. */
    private static String erreur(Fiche f, Map<String, Object> saisie) {
        try {
            FichesConfig.valider(f, saisie, AUJOURDHUI);
            return null;
        } catch (IllegalArgumentException e) {
            return e.getMessage();
        }
    }

    private static Map<String, Object> valide(Fiche f, Map<String, Object> saisie) {
        return FichesConfig.valider(f, saisie, AUJOURDHUI);
    }

    private static List<String> codes(FichesConfig c) {
        List<String> r = new ArrayList<>();
        for (Fiche f : c.fiches()) {
            r.add(f.code());
        }
        return r;
    }

    private static String texteDe(int n, char c) {
        return String.valueOf(c).repeat(n);
    }

    // ── Configuration absente ou abîmée ─────────────────────────

    @Test
    void absenteVideOuIllisibleDonneAucuneFiche() {
        assertTrue(cfg(null).estVide());
        assertTrue(cfg("").estVide());
        assertTrue(cfg("   ").estVide());
        assertTrue(cfg("pas du json").estVide());
        assertTrue(cfg("{").estVide());
        assertTrue(cfg("42").estVide());
        assertTrue(cfg("\"texte\"").estVide());
        assertTrue(cfg("null").estVide());
        assertTrue(cfg("[]").estVide());
        assertTrue(cfg("{}").estVide());
        assertTrue(cfg("{\"fiches\":\"x\"}").estVide());
        assertTrue(FichesConfig.parDefaut().estVide());
        assertNull(FichesConfig.depuisJsonUneFiche(null));
        assertNull(FichesConfig.depuisJsonUneFiche("pas du json"));
        assertNull(FichesConfig.depuisJsonUneFiche("[1,2]"));
    }

    @Test
    void uneFicheIncompleteEstIgnoreeLesAutresRestent() {
        String bonne = "{\"code\":\"OK\",\"etape\":\"CREE\",\"acteur\":\"CLIENT\",\"champs\":[{\"code\":\"x\"}]}";
        assertTrue(cfg("{\"fiches\":[{\"etape\":\"CREE\",\"acteur\":\"CLIENT\",\"champs\":[{\"code\":\"x\"}]}]}").estVide(),
                "sans code");
        assertTrue(cfg("{\"fiches\":[{\"code\":\"A\",\"acteur\":\"CLIENT\",\"champs\":[{\"code\":\"x\"}]}]}").estVide(),
                "sans étape");
        assertTrue(cfg("{\"fiches\":[{\"code\":\"A\",\"etape\":\"CREE\",\"champs\":[{\"code\":\"x\"}]}]}").estVide(),
                "sans acteur");
        assertTrue(cfg("{\"fiches\":[{\"code\":\"A\",\"etape\":\"CREE\",\"acteur\":\"ADMIN\",\"champs\":[{\"code\":\"x\"}]}]}")
                .estVide(), "acteur inconnu");
        assertTrue(cfg("{\"fiches\":[{\"code\":\"A\",\"etape\":\"CREE\",\"acteur\":\"CLIENT\"}]}").estVide(),
                "sans champ");
        assertTrue(cfg("{\"fiches\":[{\"code\":\"A\",\"etape\":\"CREE\",\"acteur\":\"CLIENT\",\"champs\":[{\"code\":\"1x\"}]}]}")
                .estVide(), "aucun champ utilisable");
        assertTrue(cfg("{\"fiches\":[\"texte\",42,null,[]]}").estVide());
        FichesConfig c = cfg("{\"fiches\":[{\"code\":\"X\"}, " + bonne + ", 7]}");
        assertEquals(List.of("OK"), codes(c));
    }

    @Test
    void uneListeNueEstAcceptee() {
        FichesConfig c = cfg("[{\"code\":\"A\",\"etape\":\"CREE\",\"acteur\":\"CLIENT\",\"champs\":[{\"code\":\"x\"}]}]");
        assertEquals(List.of("A"), codes(c));
    }

    @Test
    void leCodeEstNormaliseEtLaRechercheIgnoreLaCasse() {
        FichesConfig c = cfg("{\"fiches\":[{\"code\":\"compte rendu\",\"etape\":\"CREE\",\"acteur\":\"client\","
                + "\"champs\":[{\"code\":\"x\"}]}]}");
        assertEquals(List.of("COMPTE_RENDU"), codes(c));
        assertTrue(c.fiche("compte-rendu").isPresent());
        assertTrue(c.fiche("Compte_Rendu").isPresent());
        assertTrue(c.fiche("  COMPTE RENDU ").isPresent());
        assertFalse(c.fiche("autre").isPresent());
        assertFalse(c.fiche("").isPresent());
        assertFalse(c.fiche(null).isPresent());
        assertEquals("Compte rendu", c.fiches().get(0).titre(), "titre par défaut tiré du code");
    }

    @Test
    void unCodeTropLongEstCoupeAQuaranteCaracteres() {
        String long50 = "{\"fiches\":[{\"code\":\"" + texteDe(50, 'a') + "\",\"etape\":\"CREE\",\"acteur\":\"CLIENT\","
                + "\"champs\":[{\"code\":\"x\"}]}]}";
        assertEquals(texteDe(40, 'A'), cfg(long50).fiches().get(0).code(), "coupé à 40, sans rien perdre au début");
        // Le séparateur qui tomberait juste à la coupure est retiré
        String coupeSurSeparateur = "{\"fiches\":[{\"code\":\"" + texteDe(39, 'a') + " bbbbbb\",\"etape\":\"CREE\","
                + "\"acteur\":\"CLIENT\",\"champs\":[{\"code\":\"x\"}]}]}";
        assertEquals(texteDe(39, 'A'), cfg(coupeSurSeparateur).fiches().get(0).code());
    }

    @Test
    void lePremierCodeGagneEnCasDeDoublon() {
        String f1 = "{\"code\":\"A\",\"titre\":\"Premier\",\"etape\":\"CREE\",\"acteur\":\"CLIENT\",\"champs\":[{\"code\":\"x\"}]}";
        String f2 = "{\"code\":\"a\",\"titre\":\"Second\",\"etape\":\"CREE\",\"acteur\":\"CLIENT\",\"champs\":[{\"code\":\"x\"}]}";
        FichesConfig c = cfg("{\"fiches\":[" + f1 + "," + f2 + "]}");
        assertEquals(1, c.fiches().size());
        assertEquals("Premier", c.fiches().get(0).titre());
    }

    @Test
    void lesPlafondsProtegentLaBase() {
        StringBuilder fiches = new StringBuilder();
        for (int i = 0; i < 25; i++) {
            fiches.append(i == 0 ? "" : ",").append("{\"code\":\"F").append(i)
                    .append("\",\"etape\":\"CREE\",\"acteur\":\"CLIENT\",\"champs\":[{\"code\":\"x\"}]}");
        }
        assertEquals(20, cfg("{\"fiches\":[" + fiches + "]}").fiches().size(), "20 fiches au plus");

        List<String> champs = new ArrayList<>();
        for (int i = 0; i < 30; i++) {
            champs.add("{\"code\":\"c" + i + "\"}");
        }
        assertEquals(25, fiche(champs.toArray(new String[0])).champs().size(), "25 champs au plus");

        StringBuilder valeurs = new StringBuilder();
        for (int i = 0; i < 50; i++) {
            valeurs.append(i == 0 ? "" : ",").append("\"v").append(i).append("\"");
        }
        Champ liste = fiche("{\"code\":\"l\",\"type\":\"LIST\",\"valeurs\":[" + valeurs + "]}").champs().get(0);
        assertEquals(40, liste.valeurs().size(), "40 choix au plus");

        Fiche f = premiere("{\"fiches\":[{\"code\":\"A\",\"etape\":[\"e1\",\"e2\",\"e3\",\"e4\",\"e5\",\"e6\",\"e7\",\"e8\"],"
                + "\"acteur\":\"CLIENT\",\"champs\":[{\"code\":\"x\"}]}]}");
        assertEquals(6, f.etapes().size(), "6 noms d'étape au plus");
    }

    // ── Étapes ──────────────────────────────────────────────────

    @Test
    void uneEtapeOuUneListeDeNomsEquivalents() {
        Fiche simple = premiere("{\"fiches\":[{\"code\":\"A\",\"etape\":\"Diagnostic\",\"acteur\":\"CLIENT\","
                + "\"champs\":[{\"code\":\"x\"}]}]}");
        assertEquals(List.of("Diagnostic"), simple.etapes());
        assertEquals("Diagnostic", simple.etape());

        Fiche liste = premiere("{\"fiches\":[{\"code\":\"A\",\"etape\":[\"reparation\",\"EN_REPARATION\",\"en-réparation\",42,\"\"],"
                + "\"acteur\":\"CLIENT\",\"champs\":[{\"code\":\"x\"}]}]}");
        assertEquals(List.of("reparation", "EN_REPARATION"), liste.etapes(), "doublons et non-textes écartés");
        assertEquals("reparation", liste.etape(), "l'étape principale est la première");
    }

    @Test
    void laFicheSAccrocheAuPremierNomQueLaCommandePossede() {
        Fiche f = premiere("{\"fiches\":[{\"code\":\"A\",\"etape\":[\"restitution\",\"ATTENTE_PAIEMENT\"],"
                + "\"acteur\":\"CLIENT\",\"champs\":[{\"code\":\"x\"}]}]}");
        assertEquals(Optional.of("restitution"),
                f.etapeDans(List.of("CREE", "CONFIRMEE", "restitution", "ATTENTE_PAIEMENT", "CLOTUREE")));
        assertEquals(Optional.of("ATTENTE_PAIEMENT"),
                f.etapeDans(List.of("CREE", "CONFIRMEE", "ATTENTE_PAIEMENT", "CLOTUREE")));
        assertEquals(Optional.of("restitution"), f.etapeDans(List.of("CREE", " RESTITUTION ")).map(String::toLowerCase));
        assertFalse(f.etapeDans(List.of("CREE", "CLOTUREE")).isPresent());
        assertFalse(f.etapeDans(List.of()).isPresent());
        assertFalse(f.etapeDans(null).isPresent());
    }

    @Test
    void laCleIgnoreCasseAccentsEtSeparateurs() {
        assertEquals(FichesConfig.cle("En réparation"), FichesConfig.cle("EN_REPARATION"));
        assertEquals(FichesConfig.cle("en-reparation"), FichesConfig.cle("EN_REPARATION"));
        assertEquals("EN_REPARATION", FichesConfig.cle("en réparation"));
        assertEquals("", FichesConfig.cle(null));
        assertEquals("", FichesConfig.cle("   "));
        assertEquals("", FichesConfig.cle("!!!"));
    }

    @Test
    void positionEnCoursOuStatut() {
        assertEquals("diagnostic", FichesConfig.position("EN_COURS", "diagnostic"));
        assertEquals("reparation", FichesConfig.position("en_cours", " reparation "));
        assertEquals("EN_COURS", FichesConfig.position("EN_COURS", null));
        assertEquals("EN_COURS", FichesConfig.position("EN_COURS", "  "));
        assertEquals("CONFIRMEE", FichesConfig.position("CONFIRMEE", "diagnostic"));
        assertEquals("CREE", FichesConfig.position("CREE", null));
        assertEquals("", FichesConfig.position(null, null));
    }

    @Test
    void indexEtapeIgnoreCasseEtAccents() {
        List<String> etapes = List.of("CREE", "CONFIRMEE", "Réparation", "CLOTUREE");
        assertEquals(2, FichesConfig.indexEtape(etapes, "reparation"));
        assertEquals(0, FichesConfig.indexEtape(etapes, " cree "));
        assertEquals(-1, FichesConfig.indexEtape(etapes, "livraison"));
        assertEquals(-1, FichesConfig.indexEtape(etapes, null));
        assertEquals(-1, FichesConfig.indexEtape(null, "CREE"));
    }

    @Test
    void situationDeLaCommandeParRapportALEtapeDeLaFiche() {
        Fiche f = premiere("{\"fiches\":[{\"code\":\"D\",\"etape\":\"diagnostic\",\"acteur\":\"PRESTATAIRE\","
                + "\"champs\":[{\"code\":\"x\"}]}]}");
        List<String> etapes = List.of("CREE", "CONFIRMEE", "diagnostic", "reparation", "ATTENTE_PAIEMENT", "CLOTUREE");
        assertEquals(new Situation(true, false, false), FichesConfig.situation(etapes, "CREE", f));
        assertEquals(new Situation(true, true, false), FichesConfig.situation(etapes, "diagnostic", f));
        assertEquals(new Situation(true, true, true), FichesConfig.situation(etapes, "reparation", f));
        assertEquals(new Situation(true, true, true), FichesConfig.situation(etapes, "CLOTUREE", f));
        assertEquals(new Situation(true, false, false), FichesConfig.situation(etapes, "inconnue", f));
        assertEquals(new Situation(false, false, false),
                FichesConfig.situation(List.of("CREE", "livraison", "CLOTUREE"), "livraison", f));
    }

    @Test
    void lesFichesDUneEtapeSontRetrouveesParTousLesNoms() {
        FichesConfig c = cfg(FichesDefauts.REPARATION);
        assertEquals(List.of("DEMANDE", "DIAGNOSTIC"), codesDe(c.deLEtape("CREE")));
        assertTrue(c.deLEtape("diagnostic").isEmpty(), "plus aucune fiche n'est attachée à l'ancienne étape « diagnostic »");
        assertEquals(List.of("COMPTE_RENDU"), codesDe(c.deLEtape("en réparation")));
        assertEquals(List.of("COMPTE_RENDU"), codesDe(c.deLEtape("reparation")));
        assertEquals(List.of("RECEPTION"), codesDe(c.deLEtape("attente_paiement")));
        assertEquals(List.of("RECEPTION"), codesDe(c.deLEtape("livraison")), "le retour de l'appareil");
        assertEquals(List.of("RECEPTION"), codesDe(c.deLEtape("en livraison")));
        assertTrue(c.deLEtape("inconnue").isEmpty());
        assertTrue(c.deLEtape(null).isEmpty());
    }

    private static List<String> codesDe(List<Fiche> fiches) {
        List<String> r = new ArrayList<>();
        for (Fiche f : fiches) {
            r.add(f.code());
        }
        return r;
    }

    // ── Qui voit, qui prévient, quelle photo ────────────────────

    @Test
    void lAuteurVoitToujoursSaFicheLesAutresSelonVisiblePar() {
        String tete = "{\"fiches\":[{\"code\":\"A\",\"etape\":\"CREE\",\"acteur\":\"PRESTATAIRE\",";
        String champs = "\"champs\":[{\"code\":\"x\"}]}]}";
        Fiche tous = premiere(tete + champs);
        assertEquals(List.of("CLIENT", "PRESTATAIRE", "AGENT"), tous.visiblePar(), "par défaut : tout le monde");
        Fiche limitee = premiere(tete + "\"visiblePar\":[\"client\",\"ADMIN\",\"n'importe quoi\",\"CLIENT\"]," + champs);
        assertEquals(List.of("CLIENT", "PRESTATAIRE"), limitee.visiblePar(), "valeurs inconnues et doublons écartés, acteur ajouté");
        assertTrue(limitee.visiblePar("CLIENT"));
        assertTrue(limitee.visiblePar("PRESTATAIRE"));
        assertFalse(limitee.visiblePar("AGENT"));
        assertFalse(limitee.visiblePar(null));
        Fiche seul = premiere(tete + "\"visiblePar\":[]," + champs);
        assertEquals(List.of("PRESTATAIRE"), seul.visiblePar(), "liste vide : seul l'acteur");
        assertFalse(seul.visiblePar("CLIENT"));
    }

    @Test
    void notificationEtPhotoSontVerifiees() {
        String debut = "{\"fiches\":[{\"code\":\"A\",\"etape\":\"CREE\",\"acteur\":\"PRESTATAIRE\",";
        String fin = ",\"champs\":[{\"code\":\"x\"}]}]}";
        Fiche f = premiere(debut + "\"notifie\":\"client\",\"message\":\"  Bonjour  \",\"bloquante\":true,"
                + "\"preuve\":\"apres_intervention\",\"preuveObligatoire\":true" + fin);
        assertEquals("CLIENT", f.notifie());
        assertEquals("Bonjour", f.message());
        assertTrue(f.bloquante());
        assertEquals("APRES_INTERVENTION", f.preuve());
        assertTrue(f.preuveObligatoire());
        Fiche g = premiere(debut + "\"notifie\":\"AGENT\",\"preuve\":\"PHOTO_BIZARRE\",\"preuveObligatoire\":true" + fin);
        assertNull(g.notifie(), "on ne notifie que le client ou le prestataire");
        assertNull(g.preuve(), "type de photo inconnu");
        assertFalse(g.preuveObligatoire(), "pas de photo exigée sans type de photo");
        assertFalse(g.bloquante());
        assertNull(g.message());
        Fiche h = premiere(debut + "\"icone\":\"Outil\",\"couleur\":\"mon bleu\"" + fin);
        assertEquals("outil", h.icone());
        assertNull(h.couleur(), "couleur invalide");
    }

    // ── Les champs ──────────────────────────────────────────────

    @Test
    void lesTypesAcceptentDesSynonymesEtRetombentSurTexte() {
        String[][] attendus = {
                {"TEXT", "TEXT"}, {"NUMBER", "NUMBER"}, {"nombre", "NUMBER"}, {"NUMERIC", "NUMBER"},
                {"BOOL", "BOOL"}, {"boolean", "BOOL"}, {"BOOLEEN", "BOOL"}, {"DATE", "DATE"},
                {"TIME", "TIME"}, {"heure", "TIME"}, {"DUREE", "DUREE"}, {"duration", "DUREE"},
                {"NOTE", "NOTE"}, {"rating", "NOTE"}, {"inconnu", "TEXT"}, {"", "TEXT"}
        };
        for (String[] t : attendus) {
            Champ c = fiche("{\"code\":\"c\",\"type\":\"" + t[0] + "\"}").champs().get(0);
            assertEquals(Type.valueOf(t[1]), c.type(), "type " + t[0]);
        }
        for (String nom : new String[]{"LIST", "liste", "CHOIX"}) {
            Champ c = fiche("{\"code\":\"c\",\"type\":\"" + nom + "\",\"valeurs\":[\"a\",\"b\"]}").champs().get(0);
            assertEquals(Type.LIST, c.type());
        }
        assertEquals(Type.TEXT, fiche("{\"code\":\"c\",\"type\":\"LIST\"}").champs().get(0).type(),
                "une liste sans choix devient un champ texte");
        assertEquals(Type.TEXT, fiche("{\"code\":\"c\",\"type\":\"LIST\",\"valeurs\":[\"\",\" \"]}").champs().get(0).type());
        assertEquals(Type.TEXT, fiche("{\"code\":\"c\"}").champs().get(0).type(), "sans type : texte");
        assertEquals("c", fiche("{\"code\":\"c\"}").champs().get(0).label(), "libellé par défaut : le code");
    }

    @Test
    void lesCodesDeChampInvalidesOuEnDoubleSontIgnores() {
        Fiche f = fiche("{\"code\":\"ok\"}", "{\"code\":\"1x\"}", "{\"code\":\"a b\"}", "{\"code\":\"\"}",
                "{\"code\":\"ok\",\"label\":\"Doublon\"}", "{\"code\":\"Deuxieme_Champ\"}", "{\"label\":\"sans code\"}", "7");
        List<String> codes = new ArrayList<>();
        for (Champ c : f.champs()) {
            codes.add(c.code());
        }
        assertEquals(List.of("ok", "Deuxieme_Champ"), codes, "la casse du code est gardée, l'ordre aussi");
        assertEquals(Optional.of("ok"), f.champ("ok").map(Champ::code));
        assertFalse(f.champ("OK").isPresent(), "les codes de champ sont sensibles à la casse");
        assertFalse(f.champ(null).isPresent());
    }

    @Test
    void lesBornesIncoherentesEtLesPetitsReglagesSontRamenesALaRaison() {
        Champ n = fiche("{\"code\":\"n\",\"type\":\"NUMBER\",\"min\":10,\"max\":5}").champs().get(0);
        assertNull(n.min());
        assertNull(n.max());
        Champ ok = fiche("{\"code\":\"n\",\"type\":\"NUMBER\",\"min\":0,\"max\":5.5,\"entier\":true,\"unite\":\"kg\"}").champs().get(0);
        assertEquals(0.0, ok.min());
        assertEquals(5.5, ok.max());
        assertTrue(ok.entier());
        assertEquals("kg", ok.unite());
        assertFalse(fiche("{\"code\":\"t\",\"type\":\"TEXT\",\"entier\":true}").champs().get(0).entier(),
                "« entier » ne concerne que les nombres");
        assertEquals(1, fiche("{\"code\":\"t\"}").champs().get(0).lignes());
        assertEquals(6, fiche("{\"code\":\"t\",\"lignes\":50}").champs().get(0).lignes());
        assertEquals(1, fiche("{\"code\":\"t\",\"lignes\":-3}").champs().get(0).lignes());
        assertEquals(1, fiche("{\"code\":\"t\",\"type\":\"LIST\",\"valeurs\":[\"a\"],\"lignes\":4}").champs().get(0).lignes(),
                "plusieurs lignes : seulement pour du texte");
        assertEquals(15, fiche("{\"code\":\"d\",\"type\":\"DUREE\"}").champs().get(0).pas(), "pas par défaut");
        assertEquals(240, fiche("{\"code\":\"d\",\"type\":\"DUREE\",\"pas\":9999}").champs().get(0).pas());
        assertEquals(1, fiche("{\"code\":\"d\",\"type\":\"DUREE\",\"pas\":0}").champs().get(0).pas());
        assertFalse(fiche("{\"code\":\"d\",\"type\":\"TEXT\",\"futur\":true}").champs().get(0).futur(),
                "« futur » ne concerne que les dates");
        assertTrue(fiche("{\"code\":\"d\",\"type\":\"DATE\",\"futur\":true}").champs().get(0).futur());
    }

    @Test
    void lesChoixSontNettoyesEtAdresseSiRetombeSurLesChoixConnus() {
        Champ c = fiche("{\"code\":\"l\",\"type\":\"LIST\",\"valeurs\":[\" Oui \",\"oui\",\"Non\",\"\",[1]],"
                + "\"adresseSi\":[\"OUI\",\"jamais\",\"oui\"]}").champs().get(0);
        assertEquals(List.of("Oui", "Non"), c.valeurs(), "espaces ôtés, doublons (casse) et vides écartés");
        assertEquals(List.of("Oui"), c.adresseSi(), "adresseSi : seulement des choix existants, sans doublon");
        Champ t = fiche("{\"code\":\"t\",\"adresseSi\":[\"x\"]}").champs().get(0);
        assertTrue(t.adresseSi().isEmpty(), "adresseSi ne concerne que les listes");
    }

    @Test
    void agendaExigeUneDateEtUneHeureDeVraisChamps() {
        String champs = "\"champs\":[{\"code\":\"jour\",\"type\":\"DATE\"},{\"code\":\"heure\",\"type\":\"TIME\"},"
                + "{\"code\":\"duree\",\"type\":\"DUREE\"},{\"code\":\"autre\"}]";
        String tete = "{\"fiches\":[{\"code\":\"A\",\"etape\":\"CREE\",\"acteur\":\"CLIENT\",";
        Fiche complet = premiere(tete + "\"agenda\":{\"date\":\"jour\",\"heure\":\"heure\",\"duree\":\"duree\"}," + champs + "}]}");
        assertEquals(new Agenda("jour", "heure", "duree"), complet.agenda());
        Fiche sansDuree = premiere(tete + "\"agenda\":{\"date\":\"jour\",\"heure\":\"heure\",\"duree\":\"autre\"}," + champs + "}]}");
        assertEquals(new Agenda("jour", "heure", null), sansDuree.agenda(), "la durée doit être un champ DUREE");
        assertNull(premiere(tete + "\"agenda\":{\"date\":\"autre\",\"heure\":\"heure\"}," + champs + "}]}").agenda());
        assertNull(premiere(tete + "\"agenda\":{\"date\":\"jour\",\"heure\":\"inconnu\"}," + champs + "}]}").agenda());
        assertNull(premiere(tete + "\"agenda\":{\"date\":\"jour\"}," + champs + "}]}").agenda());
        assertNull(premiere(tete + "\"agenda\":\"oui\"," + champs + "}]}").agenda());
        assertNull(premiere(tete + champs + "}]}").agenda());
    }

    @Test
    void copieDeDoitDesignerUneFicheEtUnChamp() {
        assertEquals("DEMANDE.dateRdv", fiche("{\"code\":\"d\",\"copieDe\":\"demande.dateRdv\"}").champs().get(0).copieDe());
        assertEquals("COMPTE_RENDU.x", fiche("{\"code\":\"d\",\"copieDe\":\"compte rendu.x\"}").champs().get(0).copieDe());
        assertNull(fiche("{\"code\":\"d\",\"copieDe\":\"sansPoint\"}").champs().get(0).copieDe());
        assertNull(fiche("{\"code\":\"d\",\"copieDe\":\".champ\"}").champs().get(0).copieDe());
        assertNull(fiche("{\"code\":\"d\",\"copieDe\":\"FICHE.\"}").champs().get(0).copieDe());
        assertNull(fiche("{\"code\":\"d\",\"copieDe\":\"FICHE.1x\"}").champs().get(0).copieDe());
        assertNull(fiche("{\"code\":\"d\"}").champs().get(0).copieDe());
        assertEquals("A.x", fiche("{\"code\":\"d\",\"copieDe\":\"a.x\"}").champs().get(0).copieDe(),
                "un code de fiche d'une seule lettre est valide");
    }

    // ── Contrôle d'une saisie ───────────────────────────────────

    @Test
    void leTexteEstNettoyeEtBorne() {
        Fiche f = fiche("{\"code\":\"t\",\"label\":\"Texte\",\"type\":\"TEXT\"}");
        assertEquals("a b c", valide(f, v("t", "  a   b \u0007c  ")).get("t"));
        assertEquals("a b", valide(f, v("t", "a\nb")).get("t"), "un champ d'une ligne n'a pas de saut de ligne");
        assertEquals("5", valide(f, v("t", 5)).get("t"), "un nombre devient du texte");
        assertTrue(valide(f, v("t", "   ")).isEmpty(), "vide : absent");
        assertTrue(valide(f, v()).isEmpty());
        assertTrue(valide(f, null).isEmpty());
        assertTrue(valide(f, v("t", null)).isEmpty());
        assertEquals(texteDe(200, 'x'), valide(f, v("t", texteDe(200, 'x'))).get("t"));
        assertEquals("« Texte » est trop long (200 caractères au plus)", erreur(f, v("t", texteDe(201, 'x'))));
        assertEquals("« Texte » : valeur invalide", erreur(f, v("t", List.of("a"))));
        assertEquals("« Texte » : valeur invalide", erreur(f, v("t", Map.of("a", 1))));
        Fiche court = fiche("{\"code\":\"t\",\"label\":\"Code\",\"type\":\"TEXT\",\"max\":10}");
        assertEquals("« Code » est trop long (10 caractères au plus)", erreur(court, v("t", texteDe(11, 'x'))));
        assertNull(erreur(court, v("t", texteDe(10, 'x'))));
        Fiche requis = fiche("{\"code\":\"t\",\"label\":\"Panne\",\"type\":\"TEXT\",\"requis\":true}");
        assertEquals("« Panne » est obligatoire", erreur(requis, v()));
        assertEquals("« Panne » est obligatoire", erreur(requis, v("t", "  ")));
        assertEquals("« Panne » est obligatoire", erreur(requis, null));
    }

    @Test
    void leTexteMultilignePermetDesParagraphes() {
        Fiche f = fiche("{\"code\":\"t\",\"type\":\"TEXT\",\"lignes\":3}");
        assertEquals("a\n\nb c", valide(f, v("t", "a\r\n\r\n\r\nb  c\n")).get("t"));
        assertEquals(texteDe(1000, 'x'), valide(f, v("t", texteDe(1000, 'x'))).get("t"));
        assertNotNull(erreur(f, v("t", texteDe(1001, 'x'))));
    }

    @Test
    void leNombreAccepteLaVirguleEtLesEspaces() {
        Fiche f = fiche("{\"code\":\"n\",\"label\":\"Poids\",\"type\":\"NUMBER\"}");
        assertEquals(12.5, valide(f, v("n", "12,5")).get("n"));
        assertEquals(1200L, valide(f, v("n", "1 200")).get("n"));
        assertEquals(1200L, valide(f, v("n", "1 200")).get("n"));
        assertEquals(12L, valide(f, v("n", 12.0)).get("n"), "un entier reste un entier");
        assertEquals(7L, valide(f, v("n", 7)).get("n"));
        assertEquals(-3L, valide(f, v("n", "-3")).get("n"));
        assertTrue(valide(f, v("n", "")).isEmpty(), "vide : absent");
        assertEquals("« Poids » : valeur invalide", erreur(f, v("n", "abc")));
        assertEquals("« Poids » : valeur invalide", erreur(f, v("n", "NaN")));
        assertEquals("« Poids » : valeur invalide", erreur(f, v("n", "Infinity")));
        assertEquals("« Poids » : valeur invalide", erreur(f, v("n", Double.POSITIVE_INFINITY)));
        assertEquals("« Poids » : valeur invalide", erreur(f, v("n", List.of(1))));
        assertEquals("« Poids » : valeur invalide", erreur(f, v("n", true)));
    }

    @Test
    void leNombreRespecteSesBornesEtSonCaractereEntier() {
        Fiche f = fiche("{\"code\":\"g\",\"label\":\"Garantie\",\"type\":\"NUMBER\",\"min\":0,\"max\":365,\"entier\":true}");
        assertNull(erreur(f, v("g", 0)));
        assertNull(erreur(f, v("g", 365)));
        assertEquals("« Garantie » ne peut pas être inférieur à 0", erreur(f, v("g", -1)));
        assertEquals("« Garantie » ne peut pas dépasser 365", erreur(f, v("g", 366)));
        assertEquals("« Garantie » doit être un nombre entier", erreur(f, v("g", "2,5")));
        Fiche d = fiche("{\"code\":\"p\",\"label\":\"Poids\",\"type\":\"NUMBER\",\"min\":0.5}");
        assertEquals("« Poids » ne peut pas être inférieur à 0.5", erreur(d, v("p", "0,4")));
        assertNull(erreur(d, v("p", "0,5")));
        assertEquals("« Garantie » est obligatoire", erreur(fiche("{\"code\":\"g\",\"label\":\"Garantie\",\"type\":\"NUMBER\","
                + "\"requis\":true}"), v("g", "")));
    }

    @Test
    void laListeRendLaValeurDeLaConfiguration() {
        Fiche f = fiche("{\"code\":\"l\",\"label\":\"Test final\",\"type\":\"LIST\",\"valeurs\":[\"Oui\",\"Non\",\"À confirmer\"]}");
        assertEquals("Oui", valide(f, v("l", "oui")).get("l"));
        assertEquals("Non", valide(f, v("l", "  NON ")).get("l"));
        assertEquals("À confirmer", valide(f, v("l", "à confirmer")).get("l"));
        assertEquals("« Test final » : choisissez une des valeurs proposées", erreur(f, v("l", "peut-être")));
        assertEquals("« Test final » : valeur invalide", erreur(f, v("l", List.of("Oui"))));
        assertTrue(valide(f, v("l", "")).isEmpty());
    }

    @Test
    void leBooleenAccepteOuiNonEtLesBooleens() {
        Fiche f = fiche("{\"code\":\"b\",\"label\":\"Urgent\",\"type\":\"BOOL\"}");
        for (Object vrai : new Object[]{true, "true", "TRUE", "oui", " Oui ", "1"}) {
            assertEquals(Boolean.TRUE, valide(f, v("b", vrai)).get("b"), "vrai : " + vrai);
        }
        for (Object faux : new Object[]{false, "false", "non", "NON", "0"}) {
            assertEquals(Boolean.FALSE, valide(f, v("b", faux)).get("b"), "faux : " + faux);
        }
        assertTrue(valide(f, v("b", "")).isEmpty());
        assertEquals("« Urgent » : valeur invalide", erreur(f, v("b", "peut-être")));
    }

    @Test
    void laDateEstIsoEtLeFuturTolereUnJour() {
        Fiche f = fiche("{\"code\":\"d\",\"label\":\"Date\",\"type\":\"DATE\"}");
        assertEquals("2026-12-20", valide(f, v("d", "2026-12-20")).get("d"));
        assertEquals("2026-12-20", valide(f, v("d", "2026-12-20T10:30:00")).get("d"), "l'heure éventuelle est ignorée");
        assertEquals("2020-01-01", valide(f, v("d", "2020-01-01")).get("d"), "le passé est permis sans « futur »");
        assertEquals("« Date » : date invalide (jj/mm/aaaa)", erreur(f, v("d", "20/12/2026")));
        assertEquals("« Date » : date invalide (jj/mm/aaaa)", erreur(f, v("d", "2026-13-40")));
        Fiche futur = fiche("{\"code\":\"d\",\"label\":\"Date\",\"type\":\"DATE\",\"futur\":true}");
        assertNull(erreur(futur, v("d", "2026-12-14")), "aujourd'hui");
        assertNull(erreur(futur, v("d", "2026-12-13")), "hier : un jour de tolérance (fuseaux horaires)");
        assertEquals("« Date » ne peut pas être dans le passé", erreur(futur, v("d", "2026-12-12")));
        assertEquals("« Date » ne peut pas être dans le passé", erreur(futur, v("d", "2020-01-01")));
        assertNull(erreur(futur, v("d", "2030-01-01")));
    }

    @Test
    void lHeureSeNormaliseEnHeuresMinutes() {
        Fiche f = fiche("{\"code\":\"h\",\"label\":\"Heure\",\"type\":\"TIME\"}");
        assertEquals("09:05", valide(f, v("h", "9:5")).get("h"));
        assertEquals("10:30", valide(f, v("h", "10:30")).get("h"));
        assertEquals("10:30", valide(f, v("h", "10:30:15")).get("h"));
        assertEquals("00:00", valide(f, v("h", "0:00")).get("h"));
        for (String mauvaise : new String[]{"25:00", "10:61", "abc", "10", "1:2:3:4", "-1:00"}) {
            assertEquals("« Heure » : heure invalide (hh:mm)", erreur(f, v("h", mauvaise)), "heure : " + mauvaise);
        }
        assertTrue(valide(f, v("h", " ")).isEmpty());
    }

    @Test
    void laDureeEstUnNombreEntierDeMinutesDansLesBornes() {
        Fiche f = fiche("{\"code\":\"d\",\"label\":\"Durée\",\"type\":\"DUREE\"}");
        assertEquals(5L, valide(f, v("d", 5)).get("d"));
        assertEquals(90L, valide(f, v("d", "90")).get("d"));
        assertEquals(1440L, valide(f, v("d", 1440)).get("d"));
        assertEquals("« Durée » doit être entre 5 et 1440 minutes", erreur(f, v("d", 4)));
        assertEquals("« Durée » doit être entre 5 et 1440 minutes", erreur(f, v("d", 1441)));
        assertEquals("« Durée » doit être un nombre entier de minutes", erreur(f, v("d", "30,5")));
        assertEquals("« Durée » : valeur invalide", erreur(f, v("d", "longtemps")));
        Fiche soin = fiche("{\"code\":\"d\",\"label\":\"Durée\",\"type\":\"DUREE\",\"min\":30,\"max\":480,\"pas\":30}");
        assertEquals("« Durée » doit être entre 30 et 480 minutes", erreur(soin, v("d", 15)));
        assertNull(erreur(soin, v("d", 480)));
        assertEquals("« Durée » est obligatoire", erreur(fiche("{\"code\":\"d\",\"label\":\"Durée\",\"type\":\"DUREE\","
                + "\"requis\":true}"), v("d", "")));
    }

    @Test
    void laNoteVaDeUnAuMaximum() {
        Fiche f = fiche("{\"code\":\"n\",\"label\":\"Note\",\"type\":\"NOTE\"}");
        assertEquals(1L, valide(f, v("n", 1)).get("n"));
        assertEquals(5L, valide(f, v("n", "5")).get("n"));
        for (Object mauvaise : new Object[]{0, 6, 2.5, "3,7", -1}) {
            assertEquals("« Note » : une note de 1 à 5", erreur(f, v("n", mauvaise)), "note : " + mauvaise);
        }
        assertEquals("« Note » : valeur invalide", erreur(f, v("n", "x")));
        assertTrue(valide(f, v("n", "")).isEmpty());
        Fiche dix = fiche("{\"code\":\"n\",\"label\":\"Note\",\"type\":\"NOTE\",\"max\":10}");
        assertNull(erreur(dix, v("n", 10)));
        assertEquals("« Note » : une note de 1 à 10", erreur(dix, v("n", 11)));
    }

    @Test
    void seulsLesChampsDefinisSontRetenusDansLOrdreDeLaFiche() {
        Fiche f = fiche("{\"code\":\"b\"}", "{\"code\":\"a\"}", "{\"code\":\"c\"}");
        Map<String, Object> r = valide(f, v("c", "3", "intrus", "x", "a", "1", "b", "2"));
        assertEquals(List.of("b", "a", "c"), new ArrayList<>(r.keySet()));
        assertFalse(r.containsKey("intrus"));
    }

    @Test
    void lePremierChampObligatoireManquantEstCite() {
        Fiche f = fiche("{\"code\":\"a\",\"label\":\"Premier\",\"requis\":true}",
                "{\"code\":\"b\",\"label\":\"Second\",\"requis\":true}", "{\"code\":\"c\",\"label\":\"Facultatif\"}");
        assertEquals("« Premier » est obligatoire", erreur(f, v("b", "x")));
        assertEquals("« Second » est obligatoire", erreur(f, v("a", "x", "c", "y")));
        assertNull(erreur(f, v("a", "x", "b", "y")));
    }

    // ── Ce qui empêche de quitter l'étape ───────────────────────

    @Test
    void seulesLesFichesBloquantesIncompletesDeLEtapeCouranteBloquent() {
        String champ = "\"champs\":[{\"code\":\"x\"}]";
        FichesConfig c = cfg("{\"fiches\":["
                + "{\"code\":\"A\",\"etape\":\"diagnostic\",\"acteur\":\"CLIENT\",\"bloquante\":true," + champ + "},"
                + "{\"code\":\"B\",\"etape\":\"diagnostic\",\"acteur\":\"CLIENT\"," + champ + "},"
                + "{\"code\":\"C\",\"etape\":\"reparation\",\"acteur\":\"CLIENT\",\"bloquante\":true," + champ + "},"
                + "{\"code\":\"D\",\"etape\":\"diagnostic\",\"acteur\":\"CLIENT\",\"bloquante\":true," + champ + "},"
                + "{\"code\":\"E\",\"etape\":\"livraison\",\"acteur\":\"CLIENT\",\"bloquante\":true," + champ + "}]}");
        List<String> etapes = List.of("CREE", "CONFIRMEE", "diagnostic", "reparation", "CLOTUREE");
        Set<String> complets = new HashSet<>(List.of("D"));
        assertEquals(List.of("A"), codesDe(FichesConfig.bloquantes(c.fiches(), complets, etapes, "diagnostic")));
        assertEquals(List.of("C"), codesDe(FichesConfig.bloquantes(c.fiches(), complets, etapes, "reparation")));
        assertEquals(List.of("A", "D"), codesDe(FichesConfig.bloquantes(c.fiches(), new HashSet<>(), etapes, "DIAGNOSTIC")));
        assertTrue(FichesConfig.bloquantes(c.fiches(), complets, etapes, "CREE").isEmpty());
        assertTrue(FichesConfig.bloquantes(c.fiches(), complets, etapes, "").isEmpty());
        assertTrue(FichesConfig.bloquantes(c.fiches(), complets, etapes, null).isEmpty());
        assertTrue(FichesConfig.bloquantes(c.fiches(), complets, List.of(), "diagnostic").isEmpty());
    }

    // ── Bornes et petits cas limites ────────────────────────────

    @Test
    void lesTextesLongsDeLaConfigurationSontRaccourcis() {
        String json = "{\"fiches\":[{\"code\":\"A\",\"etape\":\"" + texteDe(50, 'e') + "\",\"titre\":\"" + texteDe(100, 't')
                + "\",\"description\":\"" + texteDe(400, 'd') + "\",\"message\":\"" + texteDe(400, 'm')
                + "\",\"acteur\":\"CLIENT\",\"champs\":[{\"code\":\"x\",\"label\":\"" + texteDe(100, 'l')
                + "\",\"aide\":\"" + texteDe(400, 'a') + "\",\"type\":\"LIST\",\"valeurs\":[\"" + texteDe(100, 'v')
                + "\"]}]}]}";
        Fiche f = premiere(json);
        assertEquals(40, f.etape().length(), "nom d'étape");
        assertEquals(80, f.titre().length(), "titre");
        assertEquals(300, f.description().length(), "description");
        assertEquals(300, f.message().length(), "message");
        assertEquals(80, f.champs().get(0).label().length(), "libellé du champ");
        assertEquals(300, f.champs().get(0).aide().length(), "aide du champ");
        assertEquals(80, f.champs().get(0).valeurs().get(0).length(), "valeur de liste");
    }

    @Test
    void unTexteSurPlusieursLignesPeutEtrePlusLong() {
        Fiche une = fiche("{\"code\":\"t\",\"type\":\"TEXT\"}");
        Fiche deux = fiche("{\"code\":\"t\",\"type\":\"TEXT\",\"lignes\":2}");
        assertNull(erreur(une, v("t", texteDe(200, 'a'))), "200 caractères : limite d'une ligne");
        assertNotNull(erreur(une, v("t", texteDe(201, 'a'))), "201 caractères : trop long pour une ligne");
        assertNull(erreur(deux, v("t", texteDe(500, 'a'))), "deux lignes : la limite est plus large");
        assertNull(erreur(deux, v("t", texteDe(1000, 'a'))));
        assertNotNull(erreur(deux, v("t", texteDe(1001, 'a'))));
    }

    @Test
    void uneDateAvecUneHeureEstReduiteAuJour() {
        Fiche f = fiche("{\"code\":\"d\",\"type\":\"DATE\"}");
        assertEquals("2026-12-20", valide(f, v("d", "2026-12-20")).get("d"));
        assertEquals("2026-12-20", valide(f, v("d", "2026-12-20T10:30:00")).get("d"));
        assertEquals("2026-12-20", valide(f, v("d", "2026-12-20T10:30:00Z")).get("d"));
        assertNotNull(erreur(f, v("d", "20/12/2026")));
    }

    @Test
    void sansDateOuSansHeureDeChampPasDeCreneau() {
        Map<String, Object> saisie = v("jour", "2026-12-20", "heure", "10:30", "duree", 60);
        assertFalse(FichesConfig.creneau(new Agenda(null, "heure", "duree"), saisie).isPresent(), "sans champ date");
        assertFalse(FichesConfig.creneau(new Agenda("jour", null, "duree"), saisie).isPresent(), "sans champ heure");
        assertTrue(FichesConfig.creneau(new Agenda("jour", "heure", null), saisie).isPresent());
    }

    @Test
    void leJsonNeGardeLeNombreDeLignesQueSiIlDepasseUne() {
        String simple = FichesConfig.versJson(fiche("{\"code\":\"t\",\"type\":\"TEXT\"}"));
        assertFalse(simple.contains("lignes"), "une ligne : rien à écrire");
        String triple = FichesConfig.versJson(fiche("{\"code\":\"t\",\"type\":\"TEXT\",\"lignes\":3}"));
        assertTrue(triple.contains("\"lignes\":3"), "trois lignes : écrit");
        // et la relecture redonne la même chose
        assertEquals(3, FichesConfig.depuisJsonUneFiche(triple).champs().get(0).lignes());
    }

    // ── Rendez-vous ─────────────────────────────────────────────

    @Test
    void leCreneauVientDeLaDateDeLHeureEtDeLaDuree() {
        Agenda a = new Agenda("jour", "heure", "duree");
        Optional<Creneau> c = FichesConfig.creneau(a, v("jour", "2026-12-20", "heure", "10:30", "duree", 90));
        assertTrue(c.isPresent());
        assertEquals(LocalDate.of(2026, 12, 20), c.get().date());
        assertEquals(LocalTime.of(10, 30), c.get().debut());
        assertEquals(90, c.get().dureeMinutes());
        assertEquals(LocalTime.of(12, 0), c.get().fin().toLocalTime());
        assertEquals(FichesConfig.DUREE_PAR_DEFAUT,
                FichesConfig.creneau(a, v("jour", "2026-12-20", "heure", "10:30")).get().dureeMinutes(), "durée absente");
        assertEquals(FichesConfig.DUREE_PAR_DEFAUT,
                FichesConfig.creneau(a, v("jour", "2026-12-20", "heure", "10:30", "duree", "n'importe quoi")).get().dureeMinutes());
        assertEquals(FichesConfig.DUREE_PAR_DEFAUT,
                FichesConfig.creneau(a, v("jour", "2026-12-20", "heure", "10:30", "duree", 0)).get().dureeMinutes());
        assertEquals(1440, FichesConfig.creneau(a, v("jour", "2026-12-20", "heure", "10:30", "duree", 99999)).get().dureeMinutes());
        assertEquals(1, FichesConfig.creneau(a, v("jour", "2026-12-20", "heure", "10:30", "duree", 1)).get().dureeMinutes(),
                "une minute est une durée valide");
        assertEquals(60, FichesConfig.creneau(new Agenda("jour", "heure", null),
                v("jour", "2026-12-20", "heure", "10:30", "duree", 90)).get().dureeMinutes(), "pas de champ durée : 60");
        assertFalse(FichesConfig.creneau(a, v("jour", "2026-12-20")).isPresent(), "heure absente");
        assertFalse(FichesConfig.creneau(a, v("heure", "10:30")).isPresent(), "date absente");
        assertFalse(FichesConfig.creneau(a, v("jour", "demain", "heure", "10:30")).isPresent(), "date illisible");
        assertFalse(FichesConfig.creneau(a, v("jour", "2026-12-20", "heure", "9h")).isPresent(), "heure illisible");
        assertFalse(FichesConfig.creneau(null, v("jour", "2026-12-20", "heure", "10:30")).isPresent());
        assertFalse(FichesConfig.creneau(a, null).isPresent());
    }

    @Test
    void deuxCreneauxSeChevauchentSiLUnCommenceAvantQueLAutreFinisse() {
        LocalDate j = LocalDate.of(2026, 12, 20);
        Creneau dixHeures = new Creneau(j, LocalTime.of(10, 0), 60);
        assertFalse(dixHeures.chevauche(new Creneau(j, LocalTime.of(11, 0), 60)), "bout à bout : pas de chevauchement");
        assertFalse(new Creneau(j, LocalTime.of(11, 0), 60).chevauche(dixHeures));
        assertFalse(dixHeures.chevauche(new Creneau(j, LocalTime.of(8, 0), 120)), "se termine pile à 10 h");
        assertTrue(dixHeures.chevauche(new Creneau(j, LocalTime.of(10, 59), 30)), "empiète d'une minute");
        assertTrue(dixHeures.chevauche(new Creneau(j, LocalTime.of(10, 0), 60)), "identique");
        assertTrue(dixHeures.chevauche(new Creneau(j, LocalTime.of(10, 15), 15)), "contenu");
        assertTrue(dixHeures.chevauche(new Creneau(j, LocalTime.of(9, 0), 180)), "contenant");
        assertFalse(dixHeures.chevauche(new Creneau(j.plusDays(1), LocalTime.of(10, 0), 60)), "autre jour");
        Creneau nuit = new Creneau(j, LocalTime.of(23, 30), 120);
        assertTrue(nuit.chevauche(new Creneau(j.plusDays(1), LocalTime.of(0, 30), 30)), "passe minuit");
        assertEquals(LocalDate.of(2026, 12, 21), nuit.fin().toLocalDate());
    }

    // ── Écriture / relecture de la définition gardée ────────────

    @Test
    void uneFicheEcriteEnJsonSeRelitSansPerte() {
        List<Fiche> toutes = new ArrayList<>(cfg(FichesDefauts.REPARATION).fiches());
        toutes.addAll(cfg(FichesDefauts.SOINS).fiches());
        assertEquals(8, toutes.size());
        for (Fiche f : toutes) {
            Fiche relue = FichesConfig.depuisJsonUneFiche(FichesConfig.versJson(f));
            assertEquals(f, relue, "aller-retour de " + f.code());
        }
        Fiche riche = premiere("{\"fiches\":[{\"code\":\"R\",\"etape\":[\"a\",\"b\"],\"titre\":\"Riche\",\"description\":\"D\","
                + "\"icone\":\"outil\",\"couleur\":\"vert\",\"acteur\":\"AGENT\",\"visiblePar\":[\"PRESTATAIRE\"],"
                + "\"bloquante\":true,\"notifie\":\"CLIENT\",\"message\":\"M\",\"preuve\":\"PHOTO\",\"preuveObligatoire\":true,"
                + "\"agenda\":{\"date\":\"j\",\"heure\":\"h\",\"duree\":\"d\"},\"champs\":["
                + "{\"code\":\"j\",\"type\":\"DATE\",\"futur\":true,\"requis\":true},{\"code\":\"h\",\"type\":\"TIME\"},"
                + "{\"code\":\"d\",\"type\":\"DUREE\",\"min\":10,\"max\":100,\"pas\":10,\"copieDe\":\"X.d\"},"
                + "{\"code\":\"t\",\"type\":\"TEXT\",\"lignes\":4,\"aide\":\"Aide\",\"max\":50,\"unite\":\"u\"},"
                + "{\"code\":\"n\",\"type\":\"NUMBER\",\"entier\":true,\"min\":1,\"max\":9},"
                + "{\"code\":\"l\",\"type\":\"LIST\",\"valeurs\":[\"p\",\"q\"],\"adresseSi\":[\"q\"]}]}]}");
        assertEquals(riche, FichesConfig.depuisJsonUneFiche(FichesConfig.versJson(riche)));
    }

    // ── Fiches de départ ────────────────────────────────────────

    @Test
    void reparationParDefaut() {
        FichesConfig c = cfg(FichesDefauts.REPARATION);
        assertEquals(List.of("DEMANDE", "DIAGNOSTIC", "COMPTE_RENDU", "RECEPTION"), codes(c));
        Fiche demande = c.fiche("DEMANDE").get();
        assertEquals("CREE", demande.etape());
        assertEquals("CLIENT", demande.acteur());
        assertTrue(demande.bloquante());
        assertNull(demande.agenda());
        assertEquals(5, demande.champs().size());
        assertEquals(List.of("À l'atelier", "Sur site (le technicien vient chez moi)"),
                demande.champ("lieuIntervention").get().valeurs());
        assertEquals(List.of("Sur site (le technicien vient chez moi)"), demande.champ("lieuIntervention").get().adresseSi());
        Fiche diagnostic = c.fiche("DIAGNOSTIC").get();
        assertEquals("CREE", diagnostic.etape(), "le diagnostic se fait dès la réception de l'appareil, avant le devis");
        assertTrue(diagnostic.bloquante());
        assertEquals("PRESTATAIRE", diagnostic.acteur());
        assertEquals(List.of("CLIENT", "PRESTATAIRE"), diagnostic.visiblePar());
        assertEquals("CLIENT", diagnostic.notifie());
        assertEquals("Le diagnostic de votre appareil est disponible.", diagnostic.message());
        assertEquals("AVANT_INTERVENTION", diagnostic.preuve());
        assertTrue(diagnostic.preuveObligatoire(), "photo de l'appareil à la réception : exigée");
        assertEquals(List.of("constat", "reparable", "travauxPrevus", "delaiJours"),
                diagnostic.champs().stream().map(Champ::code).toList(),
                "le coût n'est plus saisi ici : c'est le devis qui le fixe");
        assertTrue(diagnostic.champ("coutEstime").isEmpty());
        Fiche compteRendu = c.fiche("COMPTE_RENDU").get();
        assertEquals(List.of("reparation", "EN_REPARATION"), compteRendu.etapes());
        assertEquals("APRES_INTERVENTION", compteRendu.preuve());
        assertEquals("CLIENT", compteRendu.notifie());
        Fiche reception = c.fiche("RECEPTION").get();
        assertEquals(List.of("livraison", "EN_LIVRAISON", "restitution", "ATTENTE_PAIEMENT"), reception.etapes(),
                "attachée au retour de l'appareil ; au paiement pour une commande sans étape de livraison");
        assertEquals("livraison", reception.etape());
        assertEquals("CLIENT", reception.acteur());
        assertEquals("PRESTATAIRE", reception.notifie());
        assertEquals(Type.NOTE, reception.champ("note").get().type());
    }

    @Test
    void soinsParDefaut() {
        FichesConfig c = cfg(FichesDefauts.SOINS);
        assertEquals(List.of("DEMANDE", "RENDEZ_VOUS", "COMPTE_RENDU", "VALIDATION"), codes(c));
        Agenda agenda = new Agenda("dateRdv", "heureRdv", "dureeMinutes");
        Fiche demande = c.fiche("DEMANDE").get();
        assertEquals("CREE", demande.etape());
        assertEquals(agenda, demande.agenda());
        assertTrue(demande.champ("dateRdv").get().futur());
        assertEquals(Type.DUREE, demande.champ("dureeMinutes").get().type());
        assertEquals(Double.valueOf(30), demande.champ("dureeMinutes").get().min());
        assertEquals(30, demande.champ("dureeMinutes").get().pas());
        assertEquals(List.of("À domicile"), demande.champ("lieuIntervention").get().adresseSi());
        Fiche rdv = c.fiche("RENDEZ_VOUS").get();
        assertEquals(List.of("reservation", "PLANIFIEE"), rdv.etapes());
        assertEquals("PRESTATAIRE", rdv.acteur());
        assertEquals(agenda, rdv.agenda());
        assertEquals("DEMANDE.dateRdv", rdv.champ("dateRdv").get().copieDe());
        assertEquals("DEMANDE.heureRdv", rdv.champ("heureRdv").get().copieDe());
        assertEquals("DEMANDE.dureeMinutes", rdv.champ("dureeMinutes").get().copieDe());
        assertEquals("Votre rendez-vous est confirmé.", rdv.message());
        assertEquals(List.of("intervention", "EN_INTERVENTION"), c.fiche("COMPTE_RENDU").get().etapes());
        assertEquals(List.of("validation", "ATTENTE_PAIEMENT"), c.fiche("VALIDATION").get().etapes());
        assertEquals("PRESTATAIRE", c.fiche("VALIDATION").get().notifie());
    }

    @Test
    void chaqueFicheDeDepartADesTitresDesIconesEtDesChampsObligatoiresNommes() {
        List<String> icones = List.of("demande", "diagnostic", "outil", "reception", "rdv", "soin", "validation");
        List<String> couleurs = List.of("bleu", "ambre", "vert", "violet", "rouge");
        for (String json : new String[]{FichesDefauts.REPARATION, FichesDefauts.SOINS}) {
            for (Fiche f : cfg(json).fiches()) {
                assertFalse(f.titre().isBlank(), "titre de " + f.code());
                assertNotNull(f.description(), "description de " + f.code());
                assertTrue(icones.contains(f.icone()), "icône de " + f.code() + " : " + f.icone());
                assertTrue(couleurs.contains(f.couleur()), "couleur de " + f.code() + " : " + f.couleur());
                String premierObligatoire = null;
                for (Champ ch : f.champs()) {
                    if (ch.requis()) {
                        premierObligatoire = ch.label();
                        break;
                    }
                }
                if (premierObligatoire != null) {
                    assertEquals("« " + premierObligatoire + " » est obligatoire", erreur(f, new HashMap<>()), f.code());
                }
            }
        }
    }

    @Test
    void uneSaisieTypeEstAccepteePourChaqueFicheDeDepart() {
        FichesConfig r = cfg(FichesDefauts.REPARATION);
        assertNull(erreur(r.fiche("DEMANDE").get(), v("categorieAppareil", "Ordinateur", "descriptionPanne", "Écran noir",
                "lieuIntervention", "À l'atelier")));
        assertNull(erreur(r.fiche("DIAGNOSTIC").get(), v("constat", "Carte mère", "reparable", "Oui", "delaiJours", 3)));
        assertNull(erreur(r.fiche("COMPTE_RENDU").get(), v("travauxRealises", "Carte remplacée", "testFinal",
                "Fonctionne normalement", "garantieJours", 90)));
        assertNull(erreur(r.fiche("RECEPTION").get(), v("conforme", "Oui, tout est conforme", "note", 5)));
        FichesConfig s = cfg(FichesDefauts.SOINS);
        assertNull(erreur(s.fiche("DEMANDE").get(), v("typeSoin", "Massage bien-être", "dateRdv", "2026-12-20", "heureRdv", "10:00",
                "dureeMinutes", 60, "lieuIntervention", "À domicile")));
        assertNull(erreur(s.fiche("RENDEZ_VOUS").get(), v("dateRdv", "2026-12-20", "heureRdv", "10:00", "dureeMinutes", 60,
                "intervenant", "Mariama")));
        assertNull(erreur(s.fiche("COMPTE_RENDU").get(), v("dureeReelleMinutes", 75, "observations", "RAS")));
        assertNull(erreur(s.fiche("VALIDATION").get(), v("conforme", "Oui, pleinement", "note", 4)));
    }

    @Test
    void lesFichesDeDepartNeSontEcritesQueOuRienNExiste() {
        assertEquals(FichesDefauts.REPARATION, FichesDefauts.aCompleter("reparation", null));
        assertEquals(FichesDefauts.REPARATION, FichesDefauts.aCompleter("Réparation", ""));
        assertEquals(FichesDefauts.REPARATION, FichesDefauts.aCompleter("REPARATION", "   "));
        assertEquals(FichesDefauts.SOINS, FichesDefauts.aCompleter("soins", null));
        assertEquals(FichesDefauts.SOINS, FichesDefauts.aCompleter(" SOINS ", ""));
        assertNull(FichesDefauts.aCompleter("reparation", "{\"fiches\":[]}"), "une valeur déjà saisie n'est jamais écrasée");
        assertNull(FichesDefauts.aCompleter("soins", "n'importe quoi"));
        assertNull(FichesDefauts.aCompleter("pressing", null), "le pressing n'a pas de fiche");
        assertNull(FichesDefauts.aCompleter("jardinage", null));
        assertNull(FichesDefauts.aCompleter("reparation_velo", null));
        assertNull(FichesDefauts.aCompleter("", null));
        assertNull(FichesDefauts.aCompleter(null, null));
    }
}