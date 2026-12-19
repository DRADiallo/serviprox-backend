package com.serviprox.serviprox_backend;

import com.serviprox.serviprox_backend.service.FraisCommande;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * La règle des frais de déplacement : total = prestations + frais de collecte
 * + frais de livraison seulement si le client a demandé la livraison.
 * Classe pure : pas de Spring, pas de base de données.
 */
class FraisCommandeTest {

    // ═════════ Lire un montant sans risque ═════════

    @Test
    void unMontantAbsentNegatifOuNonFiniVautZero() {
        assertEquals(0.0, FraisCommande.montant(null));
        assertEquals(0.0, FraisCommande.montant(-1.0));
        assertEquals(0.0, FraisCommande.montant(Double.NaN));
        assertEquals(0.0, FraisCommande.montant(Double.POSITIVE_INFINITY));
        assertEquals(0.0, FraisCommande.montant(Double.NEGATIVE_INFINITY));
        assertEquals(0.0, FraisCommande.montant(0.0));
        assertEquals(500.0, FraisCommande.montant(500.0));
    }

    @Test
    void unFraisAbsentOuPositifEstAccepte() {
        assertEquals(0.0, FraisCommande.fraisValide(null, "frais de collecte"));
        assertEquals(0.0, FraisCommande.fraisValide(0.0, "frais de collecte"));
        assertEquals(500.0, FraisCommande.fraisValide(500.0, "frais de collecte"));
    }

    @Test
    void unFraisNegatifOuNonFiniEstRefuseAvecUnMessageClair() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> FraisCommande.fraisValide(-1.0, "frais de collecte"));
        assertEquals("Les frais de collecte ne peuvent pas être négatifs", e.getMessage());
        assertThrows(IllegalArgumentException.class,
                () -> FraisCommande.fraisValide(Double.NaN, "frais de livraison"));
        assertThrows(IllegalArgumentException.class,
                () -> FraisCommande.fraisValide(Double.POSITIVE_INFINITY, "frais de livraison"));
        assertEquals("Les frais de livraison ne peuvent pas être négatifs",
                assertThrows(IllegalArgumentException.class,
                        () -> FraisCommande.fraisValide(-0.5, "frais de livraison")).getMessage());
    }

    // ═════════ Le total ═════════

    @Test
    void sansChoixLeFraisDeLivraisonNeCompteJamais() {
        assertEquals(5000.0, FraisCommande.total(4500.0, 500.0, 500.0, null));
        assertEquals(0.0, FraisCommande.livraisonComptee(500.0, null));
    }

    @Test
    void auRetraitLeFraisDeLivraisonNeComptePas() {
        assertEquals(5000.0, FraisCommande.total(4500.0, 500.0, 500.0, false));
        assertEquals(0.0, FraisCommande.livraisonComptee(500.0, false));
    }

    @Test
    void aLaLivraisonLeFraisDeLivraisonCompte() {
        assertEquals(5500.0, FraisCommande.total(4500.0, 500.0, 500.0, true));
        assertEquals(500.0, FraisCommande.livraisonComptee(500.0, true));
    }

    @Test
    void sansFraisLeTotalEstLaSommeDesPrestations() {
        assertEquals(4500.0, FraisCommande.total(4500.0, null, null, true));
        assertEquals(4500.0, FraisCommande.total(4500.0, 0.0, 0.0, null));
    }

    @Test
    void lesFraisDeCollecteCompteToujours() {
        assertEquals(5000.0, FraisCommande.total(4500.0, 500.0, null, null));
        assertEquals(5000.0, FraisCommande.total(4500.0, 500.0, null, false));
        assertEquals(5000.0, FraisCommande.total(4500.0, 500.0, null, true));
    }

    @Test
    void desMontantsInvalidesCompteZero() {
        assertEquals(0.0, FraisCommande.total(null, -5.0, Double.NaN, true));
        assertEquals(4500.0, FraisCommande.total(4500.0, -5.0, Double.NaN, true));
    }

    // ═════════ Le client fait ou change son choix ═════════

    @Test
    void lePremierChoixDeLivraisonAjouteLeFrais() {
        assertEquals(5500.0, FraisCommande.totalApresChoix(5000.0, 500.0, null, true));
    }

    @Test
    void lePremierChoixDeRetraitNeChangeRien() {
        assertEquals(5000.0, FraisCommande.totalApresChoix(5000.0, 500.0, null, false));
    }

    @Test
    void passerDeLaLivraisonAuRetraitRetireLeFrais() {
        assertEquals(5000.0, FraisCommande.totalApresChoix(5500.0, 500.0, true, false));
    }

    @Test
    void passerDuRetraitALaLivraisonAjouteLeFrais() {
        assertEquals(5500.0, FraisCommande.totalApresChoix(5000.0, 500.0, false, true));
    }

    @Test
    void refaireLeMemeChoixNeChangeRien() {
        assertEquals(5500.0, FraisCommande.totalApresChoix(5500.0, 500.0, true, true));
        assertEquals(5000.0, FraisCommande.totalApresChoix(5000.0, 500.0, false, false));
        assertEquals(5000.0, FraisCommande.totalApresChoix(5000.0, 500.0, null, null));
    }

    @Test
    void sansFraisLeChoixNeChangeRien() {
        assertEquals(5000.0, FraisCommande.totalApresChoix(5000.0, 0.0, null, true));
        assertEquals(5000.0, FraisCommande.totalApresChoix(5000.0, null, null, true));
        assertEquals(5000.0, FraisCommande.totalApresChoix(5000.0, -20.0, true, false));
    }

    @Test
    void leTotalNeDescendJamaisSousZero() {
        assertEquals(0.0, FraisCommande.totalApresChoix(100.0, 500.0, true, false));
    }

    @Test
    void unTotalAbsentCommenceAZero() {
        assertEquals(500.0, FraisCommande.totalApresChoix(null, 500.0, null, true));
    }

    @Test
    void lAjustementDuBilanEtLesFraisDeCollecteRestentQuoiQueLeClientChoisisse() {
        // prestations 4 800 (après ajustement au bilan) + collecte 500 = 5 300 ; livraison proposée 500
        double depart = FraisCommande.total(4800.0, 500.0, 500.0, null);
        assertEquals(5300.0, depart);
        double livre = FraisCommande.totalApresChoix(depart, 500.0, null, true);
        assertEquals(5800.0, livre);
        double retrait = FraisCommande.totalApresChoix(livre, 500.0, true, false);
        assertEquals(5300.0, retrait);
    }

    @Test
    void changerPlusieursFoisDAvisRevientAuMemeTotal() {
        Boolean choix = null;
        double total = 5300.0;
        Boolean[] suite = {true, false, true, true, false, false, true, false};
        for (Boolean nouveau : suite) {
            total = FraisCommande.totalApresChoix(total, 500.0, choix, nouveau);
            choix = nouveau;
            assertEquals(Boolean.TRUE.equals(nouveau) ? 5800.0 : 5300.0, total);
        }
    }

    // ═════════ Les phrases ═════════

    @Test
    void leMontantEstEcritAvecUnEspaceEntreLesMilliers() {
        assertEquals("0 FCFA", FraisCommande.texte(0));
        assertEquals("5 FCFA", FraisCommande.texte(5));
        assertEquals("500 FCFA", FraisCommande.texte(500));
        assertEquals("1 000 FCFA", FraisCommande.texte(1000));
        assertEquals("5 500 FCFA", FraisCommande.texte(5500));
        assertEquals("12 345 FCFA", FraisCommande.texte(12345));
        assertEquals("1 234 567 FCFA", FraisCommande.texte(1234567));
        assertEquals("5 500 FCFA", FraisCommande.texte(5500.4));
        assertEquals("5 501 FCFA", FraisCommande.texte(5500.5));
        assertEquals("0 FCFA", FraisCommande.texte(-20));
        assertEquals("0 FCFA", FraisCommande.texte(Double.NaN));
        assertEquals("0 FCFA", FraisCommande.texte(Double.POSITIVE_INFINITY));
    }

    @Test
    void laReponseOuiMontreLeSupplementQuandIlExiste() {
        assertEquals("Oui, livrez-moi (+500 FCFA)", FraisCommande.libelleOui("Oui, livrez-moi", 500));
        assertEquals("Oui (+1 500 FCFA)", FraisCommande.libelleOui("  Oui ", 1500));
        assertEquals("Oui, livrez-moi", FraisCommande.libelleOui("Oui, livrez-moi", 0));
        assertEquals("Oui, livrez-moi", FraisCommande.libelleOui("Oui, livrez-moi", -5));
        assertEquals("Oui, livrez-moi", FraisCommande.libelleOui("Oui, livrez-moi", Double.NaN));
        assertEquals("Oui, livrez-moi", FraisCommande.libelleOui("Oui, livrez-moi", Double.POSITIVE_INFINITY));
        assertNull(FraisCommande.libelleOui(null, 500));
    }

    @Test
    void avantLeChoixLaPhraseDitCeQueLaLivraisonCoute() {
        assertEquals(" La livraison à domicile coûte 500 FCFA de plus.",
                FraisCommande.phraseLivraison(true, null, 500, 5000));
        assertEquals(" Frais de livraison proposés : 500 FCFA (comptés seulement si le client choisit la livraison).",
                FraisCommande.phraseLivraison(false, null, 500, 5000));
    }

    @Test
    void quandLeClientChoisitLaLivraisonLaPhraseDitLeTotal() {
        assertEquals(" Frais de livraison : 500 FCFA (total à payer : 5 500 FCFA).",
                FraisCommande.phraseLivraison(true, true, 500, 5500));
        assertEquals(" Frais de livraison : 500 FCFA (total : 5 500 FCFA).",
                FraisCommande.phraseLivraison(false, true, 500, 5500));
    }

    @Test
    void auRetraitOuSansFraisAucunePhrase() {
        assertEquals("", FraisCommande.phraseLivraison(true, false, 500, 5000));
        assertEquals("", FraisCommande.phraseLivraison(false, false, 500, 5000));
        for (Boolean choix : new Boolean[] {null, true, false}) {
            assertEquals("", FraisCommande.phraseLivraison(true, choix, 0, 5000));
            assertEquals("", FraisCommande.phraseLivraison(false, choix, -3, 5000));
            assertEquals("", FraisCommande.phraseLivraison(true, choix, Double.NaN, 5000));
            assertEquals("", FraisCommande.phraseLivraison(false, choix, Double.POSITIVE_INFINITY, 5000));
        }
    }

    @Test
    void leDevisDitCeQuiEstInclusEtCeQuiEstEnOption() {
        assertEquals(" Dont frais de collecte : 500 FCFA. Livraison à domicile en option : +500 FCFA.",
                FraisCommande.complementDevis(500.0, 500.0, null));
        assertEquals(" Dont frais de collecte : 500 FCFA.", FraisCommande.complementDevis(500.0, null, null));
        assertEquals(" Livraison à domicile en option : +500 FCFA.", FraisCommande.complementDevis(null, 500.0, null));
        assertEquals(" Dont frais de livraison : 500 FCFA.", FraisCommande.complementDevis(null, 500.0, true));
        assertEquals(" Dont frais de collecte : 500 FCFA.", FraisCommande.complementDevis(500.0, 500.0, false));
        assertEquals("", FraisCommande.complementDevis(0.0, 0.0, null));
        assertEquals("", FraisCommande.complementDevis(null, null, true));
    }
}