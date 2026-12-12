package com.serviprox.serviprox_backend;

import com.serviprox.serviprox_backend.entity.Commande;
import com.serviprox.serviprox_backend.entity.LigneCommande;
import com.serviprox.serviprox_backend.config.ConstatDefauts;
import com.serviprox.serviprox_backend.service.ConstatLignes;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * CONSTAT DE QUANTITÉ — Couche 1 (mécanisme commun) + Couche 2 (règles du service).
 *
 * Partie A (tests 1 à 15) : commande SANS configuration → règles neutres. Le mécanisme
 * est celui du modèle de référence : la quantité constatée devient la quantité facturée,
 * l'annoncée est gardée dans quantiteDeclaree. Il fonctionne pour n'importe quel service.
 *
 * Partie B (tests 16 et suivants) : la commande porte une copie de
 * ConfigurationService.constatQuantite. Le MÊME code, avec des règles différentes,
 * se comporte différemment : zéro if(typeService).
 *
 * Aucun Spring, aucune base : la classe testée ne dépend que des entités.
 */
class ConstatLignesTest {

    /** Exactement ce que l'application envoie dans detailPrix après un constat (ici une pesée). */
    private static final String CONSTAT_5_2_KG = """
            {"motif":"Après pesée — lavage et repassage : 5,2 kg (annoncé : 4 kg).",
             "montantInitial":1400,"montantFacture":1820,
             "lignes":[{"typePrestation":"lavage et repassage","unite":"kg",
                        "quantiteDeclaree":4.0,"quantiteReelle":5.2,"prixUnitaire":350.0}]}
            """;

    private static LigneCommande ligne(String nom, double quantite, String unite, double prix) {
        LigneCommande l = new LigneCommande();
        l.setTypePrestation(nom);
        l.setQuantite(quantite);
        l.setUnite(unite);
        l.setPrixUnitaire(prix);
        l.calculerMontant();
        return l;
    }

    private static Commande commande(LigneCommande... lignes) {
        Commande c = new Commande();
        c.setLignesCommande(new ArrayList<>(List.of(lignes)));
        return c;
    }

    private static void assertQuantite(double attendu, Double obtenu) {
        assertNotNull(obtenu);
        assertEquals(attendu, obtenu.doubleValue(), 1e-9);
    }

    // ═══ 1 ═══ Le cas du mémoire : 4 kg annoncés, 5,2 kg constatés
    @Test
    void constatRemplaceLaQuantiteEtGardeLAnnoncee() {
        LigneCommande lavage = ligne("lavage et repassage", 4.0, "kg", 350.0);
        Commande c = commande(lavage);

        int modifiees = ConstatLignes.appliquer(c, CONSTAT_5_2_KG);

        assertEquals(1, modifiees);
        assertQuantite(5.2, lavage.getQuantite());
        assertQuantite(4.0, lavage.getQuantiteDeclaree());
    }

    // ═══ 2 ═══ Le montant de la ligne suit la quantité (5,2 × 350 = 1 820)
    @Test
    void montantDeLigneEstRecalcule() {
        LigneCommande lavage = ligne("lavage et repassage", 4.0, "kg", 350.0);

        ConstatLignes.appliquer(commande(lavage), CONSTAT_5_2_KG);

        assertQuantite(1820.0, lavage.getMontantLigne());
    }

    // ═══ 3 ═══ Un service non cité ne bouge pas
    @Test
    void serviceNonCiteResteInchange() {
        LigneCommande lavage = ligne("lavage et repassage", 4.0, "kg", 350.0);
        LigneCommande chemise = ligne("chemise", 3.0, "pièce", 300.0);

        int modifiees = ConstatLignes.appliquer(commande(lavage, chemise), CONSTAT_5_2_KG);

        assertEquals(1, modifiees);
        assertQuantite(3.0, chemise.getQuantite());
        assertNull(chemise.getQuantiteDeclaree());
        assertQuantite(900.0, chemise.getMontantLigne());
    }

    // ═══ 4 ═══ Le prestataire rouvre le bilan et revient à l'annoncé (JSON absent)
    @Test
    void retourALAnnonceeSansJsonRestaureLaQuantite() {
        LigneCommande lavage = ligne("lavage et repassage", 4.0, "kg", 350.0);
        Commande c = commande(lavage);
        ConstatLignes.appliquer(c, CONSTAT_5_2_KG);

        int modifiees = ConstatLignes.appliquer(c, null);

        assertEquals(1, modifiees);
        assertQuantite(4.0, lavage.getQuantite());
        assertNull(lavage.getQuantiteDeclaree());
        assertQuantite(1400.0, lavage.getMontantLigne());
    }

    // ═══ 5 ═══ Retour à l'annoncé avec un JSON qui ne cite plus la ligne
    @Test
    void retourALAnnonceeAvecJsonSansLignesRestaureLaQuantite() {
        LigneCommande lavage = ligne("lavage et repassage", 4.0, "kg", 350.0);
        Commande c = commande(lavage);
        ConstatLignes.appliquer(c, CONSTAT_5_2_KG);

        ConstatLignes.appliquer(c, "{\"motif\":\"Remise de 100 FCFA\",\"montantInitial\":1400,\"montantFacture\":1300}");

        assertQuantite(4.0, lavage.getQuantite());
        assertNull(lavage.getQuantiteDeclaree());
    }

    // ═══ 6 ═══ Rejouer le même JSON ne change plus rien
    @Test
    void memeJsonDeuxFoisEstIdempotent() {
        LigneCommande lavage = ligne("lavage et repassage", 4.0, "kg", 350.0);
        Commande c = commande(lavage);

        assertEquals(1, ConstatLignes.appliquer(c, CONSTAT_5_2_KG));
        assertEquals(0, ConstatLignes.appliquer(c, CONSTAT_5_2_KG));

        assertQuantite(5.2, lavage.getQuantite());
        assertQuantite(4.0, lavage.getQuantiteDeclaree());
    }

    // ═══ 7 ═══ Deuxième correction : l'annoncée d'origine est conservée
    @Test
    void secondeCorrectionConserveLAnnoncee() {
        LigneCommande lavage = ligne("lavage et repassage", 4.0, "kg", 350.0);
        Commande c = commande(lavage);
        ConstatLignes.appliquer(c, CONSTAT_5_2_KG);

        ConstatLignes.appliquer(c, """
                {"lignes":[{"typePrestation":"lavage et repassage","quantiteDeclaree":4.0,"quantiteReelle":6.0}]}
                """);

        assertQuantite(6.0, lavage.getQuantite());
        assertQuantite(4.0, lavage.getQuantiteDeclaree());
        assertQuantite(2100.0, lavage.getMontantLigne());
    }

    // ═══ 8 ═══ JSON absent, vide, texte libre ou sans « lignes » : rien ne change
    @Test
    void jsonAbsentOuInexploitableNeChangeRien() {
        String[] entrees = {
                null, "", "   ", "Remise accordée", "[]", "5",
                "{\"motif\":\"x\"}", "{\"lignes\":\"oops\"}", "{\"lignes\":[1,2,\"a\"]}", "{pas du json"
        };
        for (String entree : entrees) {
            LigneCommande lavage = ligne("lavage et repassage", 4.0, "kg", 350.0);

            int modifiees = ConstatLignes.appliquer(commande(lavage), entree);

            assertEquals(0, modifiees);
            assertQuantite(4.0, lavage.getQuantite());
            assertNull(lavage.getQuantiteDeclaree());
        }
    }

    // ═══ 9 ═══ Quantité nulle, négative, absente ou illisible : ignorée
    @Test
    void quantiteInvalideEstIgnoree() {
        String[] quantites = {"0", "-2", "\"abc\"", "null", "true", "\"\""};
        for (String q : quantites) {
            LigneCommande lavage = ligne("lavage et repassage", 4.0, "kg", 350.0);
            String json = "{\"lignes\":[{\"typePrestation\":\"lavage et repassage\",\"quantiteReelle\":" + q + "}]}";

            int modifiees = ConstatLignes.appliquer(commande(lavage), json);

            assertEquals(0, modifiees);
            assertQuantite(4.0, lavage.getQuantite());
        }
        // entrée sans quantiteReelle du tout
        LigneCommande lavage = ligne("lavage et repassage", 4.0, "kg", 350.0);
        assertEquals(0, ConstatLignes.appliquer(commande(lavage),
                "{\"lignes\":[{\"typePrestation\":\"lavage et repassage\"}]}"));
        assertQuantite(4.0, lavage.getQuantite());
    }

    // ═══ 10 ═══ Nom apparié sans tenir compte de la casse ni des espaces
    @Test
    void nomEstAppariesansTenirCompteDeLaCasseEtDesEspaces() {
        LigneCommande lavage = ligne("Lavage  et repassage ", 4.0, "kg", 350.0);

        int modifiees = ConstatLignes.appliquer(commande(lavage), """
                {"lignes":[{"typePrestation":"  LAVAGE et   REPASSAGE","quantiteReelle":5.2}]}
                """);

        assertEquals(1, modifiees);
        assertQuantite(5.2, lavage.getQuantite());
    }

    // ═══ 11 ═══ Deux lignes de même nom : appariées dans l'ordre
    @Test
    void deuxLignesDeMemeNomSontAppariesDansLOrdre() {
        LigneCommande premiere = ligne("chemise", 2.0, "pièce", 300.0);
        LigneCommande seconde = ligne("chemise", 5.0, "pièce", 300.0);

        ConstatLignes.appliquer(commande(premiere, seconde), """
                {"lignes":[{"typePrestation":"chemise","quantiteReelle":3},
                           {"typePrestation":"chemise","quantiteReelle":6}]}
                """);

        assertQuantite(3.0, premiere.getQuantite());
        assertQuantite(6.0, seconde.getQuantite());
        assertQuantite(2.0, premiere.getQuantiteDeclaree());
        assertQuantite(5.0, seconde.getQuantiteDeclaree());
    }

    // ═══ 12 ═══ « 5,2 » écrit en texte avec une virgule est accepté
    @Test
    void quantiteEnTexteAvecVirguleEstAcceptee() {
        LigneCommande lavage = ligne("lavage et repassage", 4.0, "kg", 350.0);

        ConstatLignes.appliquer(commande(lavage),
                "{\"lignes\":[{\"typePrestation\":\"lavage et repassage\",\"quantiteReelle\":\"5,2\"}]}");

        assertQuantite(5.2, lavage.getQuantite());
    }

    // ═══ 13 ═══ Commande sans lignes (prix libre / devis) : rien à faire
    @Test
    void commandeSansLignesNeFaitRien() {
        assertEquals(0, ConstatLignes.appliquer(new Commande(), CONSTAT_5_2_KG));
        assertEquals(0, ConstatLignes.appliquer(commande(), CONSTAT_5_2_KG));
        assertEquals(0, ConstatLignes.appliquer(null, CONSTAT_5_2_KG));
    }

    // ═══ 14 ═══ Le JSON cite la ligne mais avec la quantité annoncée : pas de correction
    @Test
    void quantiteConstateeEgaleALAnnoncee() {
        LigneCommande lavage = ligne("lavage et repassage", 4.0, "kg", 350.0);

        int modifiees = ConstatLignes.appliquer(commande(lavage), """
                {"lignes":[{"typePrestation":"lavage et repassage","quantiteReelle":4.0}]}
                """);

        assertEquals(0, modifiees);
        assertQuantite(4.0, lavage.getQuantite());
        assertNull(lavage.getQuantiteDeclaree());
    }

    // ═══ 15 ═══ Plusieurs services corrigés dans le même bilan
    @Test
    void plusieursServicesCorrigesEnMemeTemps() {
        LigneCommande lavage = ligne("lavage et repassage", 4.0, "kg", 350.0);
        LigneCommande chemise = ligne("chemise", 3.0, "pièce", 300.0);
        LigneCommande boubou = ligne("boubou", 1.0, "pièce", 2000.0);

        int modifiees = ConstatLignes.appliquer(commande(lavage, chemise, boubou), """
                {"lignes":[{"typePrestation":"lavage et repassage","quantiteReelle":5.2},
                           {"typePrestation":"chemise","quantiteReelle":4}]}
                """);

        assertEquals(2, modifiees);
        assertQuantite(5.2, lavage.getQuantite());
        assertQuantite(4.0, chemise.getQuantite());
        assertQuantite(1.0, boubou.getQuantite());
        assertQuantite(1820.0, lavage.getMontantLigne());
        assertQuantite(1200.0, chemise.getMontantLigne());
        assertQuantite(2000.0, boubou.getMontantLigne());
    }

    // ════════════════════════════════════════════════════════════════
    // PARTIE B — le même code, des règles différentes selon la Couche 2
    // ════════════════════════════════════════════════════════════════

    private static Commande commandeConfiguree(String constatQuantite, LigneCommande... lignes) {
        Commande c = commande(lignes);
        c.setConstatQuantite(constatQuantite);
        return c;
    }

    private static String ligneJson(String nom, String unite, String quantite) {
        String u = unite == null ? "" : ",\"unite\":\"" + unite + "\"";
        return "{\"lignes\":[{\"typePrestation\":\"" + nom + "\"" + u + ",\"quantiteReelle\":" + quantite + "}]}";
    }

    // ═══ 16 ═══ Service sans constat ("actif": false) : le détail est ignoré
    @Test
    void serviceSansConstatIgnoreLeDetail() {
        LigneCommande lavage = ligne("lavage et repassage", 4.0, "kg", 350.0);
        Commande c = commandeConfiguree("{\"actif\":false}", lavage);

        int modifiees = ConstatLignes.appliquer(c, CONSTAT_5_2_KG);

        assertEquals(0, modifiees);
        assertQuantite(4.0, lavage.getQuantite());
        assertNull(lavage.getQuantiteDeclaree());
    }

    // ═══ 17 ═══ Une unité de nature FORFAIT n'est jamais constatée
    @Test
    void forfaitNEstJamaisConstate() {
        LigneCommande forfait = ligne("réparation écran", 1.0, null, 5000.0);
        Commande c = commandeConfiguree(ConstatDefauts.REPARATION, forfait);

        int modifiees = ConstatLignes.appliquer(c, ligneJson("réparation écran", "forfait", "3"));

        assertEquals(0, modifiees);
        assertQuantite(1.0, forfait.getQuantite());
        assertNull(forfait.getQuantiteDeclaree());
    }

    // ═══ 18 ═══ L'unité de la ligne en base sert quand le JSON n'en donne pas
    @Test
    void uniteDeLaLigneSertQuandLeJsonNenDonnePas() {
        LigneCommande forfait = ligne("réparation écran", 1.0, "forfait", 5000.0);
        Commande c = commandeConfiguree(ConstatDefauts.REPARATION, forfait);

        int modifiees = ConstatLignes.appliquer(c, ligneJson("réparation écran", null, "3"));

        assertEquals(0, modifiees);
        assertQuantite(1.0, forfait.getQuantite());
    }

    // ═══ 19 ═══ Les décimales viennent de l'unité : kg à 2 décimales
    @Test
    void mesureEstArrondieAuxDecimalesDeLUnite() {
        LigneCommande lavage = ligne("lavage et repassage", 4.0, null, 350.0);
        Commande c = commandeConfiguree(ConstatDefauts.PRESSING, lavage);

        ConstatLignes.appliquer(c, ligneJson("lavage et repassage", "kg", "5.237"));

        assertQuantite(5.24, lavage.getQuantite());
        assertQuantite(5.24 * 350.0, lavage.getMontantLigne());   // le montant suit la quantité arrondie
    }

    // ═══ 20 ═══ Un comptage est toujours entier : 2,5 pièces → 3
    @Test
    void comptageEstEntier() {
        LigneCommande chemise = ligne("chemise", 2.0, null, 300.0);
        Commande c = commandeConfiguree(ConstatDefauts.PRESSING, chemise);

        ConstatLignes.appliquer(c, ligneJson("chemise", "pièce", "2.5"));

        assertQuantite(3.0, chemise.getQuantite());
        assertQuantite(2.0, chemise.getQuantiteDeclaree());
    }

    // ═══ 21 ═══ Le MÊME JSON, deux services : « heure » n'a pas les mêmes décimales
    @Test
    void memeDetailDeuxServicesDeuxResultats() {
        String detail = ligneJson("massage", "heure", "1.26");

        LigneCommande enReparation = ligne("massage", 1.0, null, 4000.0);   // heure : 1 décimale
        ConstatLignes.appliquer(commandeConfiguree(ConstatDefauts.REPARATION, enReparation), detail);

        LigneCommande enSoins = ligne("massage", 1.0, null, 4000.0);        // heure : 2 décimales
        ConstatLignes.appliquer(commandeConfiguree(ConstatDefauts.SOINS, enSoins), detail);

        assertQuantite(1.3, enReparation.getQuantite());
        assertQuantite(1.26, enSoins.getQuantite());
    }

    // ═══ 22 ═══ Unité inconnue de la configuration : règles neutres (2 décimales, constatable)
    @Test
    void uniteInconnueUtiliseLesReglesNeutres() {
        LigneCommande tissu = ligne("tissu", 2.0, null, 1000.0);
        Commande c = commandeConfiguree(ConstatDefauts.PRESSING, tissu);

        ConstatLignes.appliquer(c, ligneJson("tissu", "mètre", "2.456"));

        assertQuantite(2.46, tissu.getQuantite());
    }

    // ═══ 23 ═══ L'unité est reconnue sans tenir compte des accents ni de la casse
    @Test
    void uniteReconnueSansAccentNiCasse() {
        LigneCommande chemise = ligne("chemise", 2.0, null, 300.0);
        Commande c = commandeConfiguree(ConstatDefauts.PRESSING, chemise);

        ConstatLignes.appliquer(c, ligneJson("chemise", "PIECES", "3.4"));   // « pièces » → comptage

        assertQuantite(3.0, chemise.getQuantite());
    }

    // ═══ 24 ═══ Quantité arrondie à 0 : ignorée (la ligne garde ou retrouve l'annoncée)
    @Test
    void quantiteArrondieAZeroEstIgnoree() {
        LigneCommande chemise = ligne("chemise", 2.0, null, 300.0);
        Commande c = commandeConfiguree(ConstatDefauts.PRESSING, chemise);

        int modifiees = ConstatLignes.appliquer(c, ligneJson("chemise", "pièce", "0.4"));

        assertEquals(0, modifiees);
        assertQuantite(2.0, chemise.getQuantite());
        assertNull(chemise.getQuantiteDeclaree());
    }

    // ═══ 25 ═══ Configuration illisible ou vide : règles neutres, le constat fonctionne
    @Test
    void configurationIllisibleEstNeutre() {
        String[] configs = {null, "", "   ", "pas du json", "[1,2]", "5", "{\"unites\":\"oops\"}"};
        for (String config : configs) {
            LigneCommande lavage = ligne("lavage et repassage", 4.0, "kg", 350.0);

            int modifiees = ConstatLignes.appliquer(commandeConfiguree(config, lavage), CONSTAT_5_2_KG);

            assertEquals(1, modifiees);
            assertQuantite(5.2, lavage.getQuantite());
        }
    }

    // ═══ 26 ═══ Un forfait cité à côté d'une mesure : seule la mesure est appliquée
    @Test
    void forfaitEtMesureDansLeMemeBilan() {
        LigneCommande lavage = ligne("lavage et repassage", 4.0, null, 350.0);
        LigneCommande livraison = ligne("livraison express", 1.0, null, 1000.0);
        Commande c = commandeConfiguree(ConstatDefauts.PRESSING, lavage, livraison);

        int modifiees = ConstatLignes.appliquer(c, """
                {"lignes":[{"typePrestation":"lavage et repassage","unite":"kg","quantiteReelle":5.2},
                           {"typePrestation":"livraison express","unite":"forfait","quantiteReelle":2}]}
                """);

        assertEquals(1, modifiees);
        assertQuantite(5.2, lavage.getQuantite());
        assertQuantite(1.0, livraison.getQuantite());
        assertNull(livraison.getQuantiteDeclaree());
    }
}