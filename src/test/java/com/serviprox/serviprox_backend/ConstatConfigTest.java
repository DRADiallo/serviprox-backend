package com.serviprox.serviprox_backend;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.serviprox.serviprox_backend.config.ConstatDefauts;
import com.serviprox.serviprox_backend.service.ConstatConfig;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * COUCHE 2 — la configuration du constat de quantité.
 *
 *   • ConstatConfig : ce que le serveur lit (actif, unités, nature, décimales)
 *   • ConstatDefauts : les valeurs de départ de pressing, réparation et soins
 *
 * Preuve que « ce qui change selon le service » est une DONNÉE : les trois services de base
 * donnent des règles différentes au même code, et un service inconnu retombe sur le neutre.
 * Aucun Spring, aucune base.
 */
class ConstatConfigTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    // ═══ 1 ═══ Sans configuration : règles neutres
    @Test
    void sansConfigurationLesReglesSontNeutres() {
        for (ConstatConfig c : new ConstatConfig[]{
                ConstatConfig.parDefaut(), ConstatConfig.depuisJson(null), ConstatConfig.depuisJson(""),
                ConstatConfig.depuisJson("pas du json"), ConstatConfig.depuisJson("[1]"), ConstatConfig.depuisJson("42")}) {
            assertEquals(true, c.actif());
            assertEquals(true, c.constatable("kg"));
            assertEquals(true, c.constatable(null));
            assertEquals(2, c.decimales("kg"));
            assertEquals(2, c.decimales(null));
        }
    }

    // ═══ 2 ═══ "actif" : absent = oui ; false = non
    @Test
    void actifParDefautPuisDesactive() {
        assertEquals(true, ConstatConfig.depuisJson("{}").actif());
        assertEquals(true, ConstatConfig.depuisJson("{\"actif\":true}").actif());
        assertEquals(false, ConstatConfig.depuisJson("{\"actif\":false}").actif());
    }

    // ═══ 3 ═══ Pressing : kg à 2 décimales, pièce entière, forfait non constatable
    @Test
    void pressing() {
        ConstatConfig c = ConstatConfig.depuisJson(ConstatDefauts.PRESSING);
        assertEquals(true, c.actif());
        assertEquals(2, c.decimales("kg"));
        assertEquals(0, c.decimales("pièce"));
        assertEquals(0, c.decimales("Pièces"));
        assertEquals(true, c.constatable("kg"));
        assertEquals(true, c.constatable("pièce"));
        assertEquals(false, c.constatable("forfait"));
        assertEquals(false, c.constatable("Forfaits"));
    }

    // ═══ 4 ═══ Réparation : heures à 1 décimale
    @Test
    void reparation() {
        ConstatConfig c = ConstatConfig.depuisJson(ConstatDefauts.REPARATION);
        assertEquals(1, c.decimales("heure"));
        assertEquals(1, c.decimales("heures"));
        assertEquals(0, c.decimales("pièce"));
        assertEquals(false, c.constatable("forfait"));
        assertEquals(2, c.decimales("kg"));            // pas une unité de ce service : neutre
    }

    // ═══ 5 ═══ Soins : heures à 2 décimales, séances entières
    @Test
    void soins() {
        ConstatConfig c = ConstatConfig.depuisJson(ConstatDefauts.SOINS);
        assertEquals(2, c.decimales("heure"));
        assertEquals(0, c.decimales("séance"));
        assertEquals(0, c.decimales("SEANCES"));
        assertEquals(false, c.constatable("forfait"));
    }

    // ═══ 6 ═══ Les trois services de base diffèrent : même question, trois réponses
    @Test
    void lesTroisServicesDonnentDesReglesDifferentes() {
        ConstatConfig pressing = ConstatConfig.depuisJson(ConstatDefauts.PRESSING);
        ConstatConfig reparation = ConstatConfig.depuisJson(ConstatDefauts.REPARATION);
        ConstatConfig soins = ConstatConfig.depuisJson(ConstatDefauts.SOINS);

        assertEquals(2, pressing.decimales("kg"));
        assertEquals(2, reparation.decimales("kg"));   // inconnu → neutre, pas de poids dans ce service
        assertEquals(1, reparation.decimales("heure"));
        assertEquals(2, soins.decimales("heure"));
        assertEquals(2, pressing.decimales("heure"));  // inconnu → neutre
    }

    // ═══ 7 ═══ Un comptage et un forfait sont toujours entiers, même si la config dit autrement
    @Test
    void comptageEtForfaitSontEntiersParNature() {
        ConstatConfig c = ConstatConfig.depuisJson("""
                {"unites":[{"code":"colis","mode":"COMPTAGE","decimales":3},
                           {"code":"lot","mode":"FORFAIT","decimales":2},
                           {"code":"m2","mode":"MESURE","decimales":3}]}
                """);
        assertEquals(0, c.decimales("colis"));
        assertEquals(0, c.decimales("lot"));
        assertEquals(3, c.decimales("m2"));
    }

    // ═══ 8 ═══ Décimales invalides : retour au neutre ; mode inconnu : mesure
    @Test
    void valeursInvalidesRetombentSurLeNeutre() {
        ConstatConfig c = ConstatConfig.depuisJson("""
                {"unites":[{"code":"a","decimales":-1},{"code":"b","decimales":99},
                           {"code":"c","decimales":"deux"},{"code":"d","mode":"bizarre","decimales":1},
                           {"code":""},{"libelle":"sans code"},5,"x"]}
                """);
        assertEquals(2, c.decimales("a"));
        assertEquals(2, c.decimales("b"));
        assertEquals(2, c.decimales("c"));
        assertEquals(1, c.decimales("d"));
        assertEquals(true, c.constatable("d"));
        assertEquals(2, c.decimales("sans code"));      // entrée sans code ignorée → inconnue → neutre
    }

    // ═══ 9 ═══ Arrondi : moitié vers le haut, selon l'unité
    @Test
    void arrondiSelonLUnite() {
        ConstatConfig c = ConstatConfig.depuisJson(ConstatDefauts.PRESSING);
        assertEquals(5.24, c.arrondir("kg", 5.237), 1e-12);
        assertEquals(2.68, c.arrondir("kg", 2.675), 1e-12);
        assertEquals(5.2, c.arrondir("kg", 5.2), 1e-12);
        assertEquals(3.0, c.arrondir("pièce", 2.5), 1e-12);
        assertEquals(2.0, c.arrondir("pièce", 2.4), 1e-12);
        assertEquals(0.0, c.arrondir("pièce", 0.4), 1e-12);
    }

    // ═══ 10 ═══ Reconnaissance de l'unité : libellé, pluriel, accents, casse, espaces
    @Test
    void uniteReconnueParCodeLibelleOuPluriel() {
        ConstatConfig c = ConstatConfig.depuisJson("""
                {"unites":[{"code":"pc","libelle":"pièce","pluriel":"pièces","mode":"COMPTAGE"}]}
                """);
        for (String u : new String[]{"pc", "PC", "pièce", "PIECE", "  pièces ", "Pieces"}) {
            assertEquals(0, c.decimales(u));
        }
        assertEquals(2, c.decimales("kg"));
    }

    // ═══ 11 ═══ Les valeurs d'amorçage sont du JSON valide avec ce que l'application attend
    @Test
    void valeursDAmorcageCompletesPourFlutter() throws Exception {
        for (String json : new String[]{ConstatDefauts.PRESSING, ConstatDefauts.REPARATION, ConstatDefauts.SOINS}) {
            JsonNode racine = MAPPER.readTree(json);
            assertEquals(true, racine.get("actif").asBoolean());
            for (String cle : new String[]{"prefixeNote", "aideSaisie", "exempleMotif", "rappelVerification"}) {
                JsonNode v = racine.get("vocabulaire").get(cle);
                assertNotNull(v);
                assertEquals(true, !v.asText().isBlank());
            }
            assertNotNull(racine.get("regles").get("motifObligatoire"));
            assertNotNull(racine.get("regles").get("controleContenuDeclare"));
            assertEquals(true, racine.get("unites").isArray() && racine.get("unites").size() >= 2);
            for (JsonNode u : racine.get("unites")) {
                assertEquals(true, !u.get("code").asText().isBlank());
                String mode = u.get("mode").asText();
                assertEquals(true, mode.equals("MESURE") || mode.equals("COMPTAGE") || mode.equals("FORFAIT"));
            }
        }
    }

    // ═══ 12 ═══ Seul le pressing contrôle le contenu déclaré ; chaque service a son vocabulaire
    @Test
    void vocabulaireEtControlesDifferentSelonLeService() throws Exception {
        JsonNode pressing = MAPPER.readTree(ConstatDefauts.PRESSING);
        JsonNode reparation = MAPPER.readTree(ConstatDefauts.REPARATION);
        JsonNode soins = MAPPER.readTree(ConstatDefauts.SOINS);

        assertEquals(true, pressing.get("regles").get("controleContenuDeclare").asBoolean());
        assertEquals(false, reparation.get("regles").get("controleContenuDeclare").asBoolean());
        assertEquals(false, soins.get("regles").get("controleContenuDeclare").asBoolean());

        assertEquals("Après pesée", pressing.get("vocabulaire").get("prefixeNote").asText());
        assertEquals("Après diagnostic", reparation.get("vocabulaire").get("prefixeNote").asText());
        assertEquals("Après la séance", soins.get("vocabulaire").get("prefixeNote").asText());
    }

    // ═══ 13 ═══ Amorçage : écrit seulement ce qui manque, n'écrase jamais l'admin
    @Test
    void amorcageNEcraseJamaisLaConfigurationDeLAdmin() {
        assertEquals(ConstatDefauts.PRESSING, ConstatDefauts.aCompleter("pressing", null));
        assertEquals(ConstatDefauts.PRESSING, ConstatDefauts.aCompleter("Pressing", ""));
        assertEquals(ConstatDefauts.REPARATION, ConstatDefauts.aCompleter("reparation", "   "));
        assertEquals(ConstatDefauts.SOINS, ConstatDefauts.aCompleter(" soins ", null));

        assertNull(ConstatDefauts.aCompleter("pressing", "{\"actif\":false}"));   // modifié par l'admin
        assertNull(ConstatDefauts.aCompleter("soins", ConstatDefauts.SOINS));       // déjà en place
    }

    // ═══ 14 ═══ Un service créé par l'admin garde les règles neutres (rien n'est écrit)
    @Test
    void serviceInconnuGardeLesReglesNeutres() {
        assertNull(ConstatDefauts.aCompleter("plomberie", null));
        assertNull(ConstatDefauts.aCompleter("", null));
        assertNull(ConstatDefauts.aCompleter(null, null));
    }
}