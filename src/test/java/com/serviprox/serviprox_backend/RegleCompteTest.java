package com.serviprox.serviprox_backend;

import com.serviprox.serviprox_backend.service.RegleCompte;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * « Mon compte » : prénom, nom, téléphone, mot de passe, et qui peut gérer un profil.
 * Règles pures : aucune base, aucun Spring.
 */
class RegleCompteTest {

    // ── Prénom et nom ───────────────────────────────────────────────

    @Test
    void nettoyerRetireLesEspacesEtLesVidesDonnentNull() {
        assertEquals("Oumou Diallo", RegleCompte.nettoyer("  Oumou    Diallo "));
        assertNull(RegleCompte.nettoyer("   "));
        assertNull(RegleCompte.nettoyer(""));
        assertNull(RegleCompte.nettoyer(null));
    }

    @Test
    void unNomDoitAvoirEntreDeuxEtCinquanteCaracteres() {
        assertNull(RegleCompte.erreurNom("Al"));
        assertNull(RegleCompte.erreurNom("Oumou"));
        assertNull(RegleCompte.erreurNom("A".repeat(50)));
        assertEquals("Minimum 2 caractères", RegleCompte.erreurNom("A"));
        assertEquals("Maximum 50 caractères", RegleCompte.erreurNom("A".repeat(51)));
        assertEquals("Obligatoire", RegleCompte.erreurNom(null));
    }

    // ── Téléphone ───────────────────────────────────────────────────

    @Test
    void unNumeroSenegalaisSEcritToujoursAvecSonIndicatif() {
        assertEquals("+221771110001", RegleCompte.normaliserTelephone("+221 77 111 00 01"));
        assertEquals("+221771110001", RegleCompte.normaliserTelephone("77 111 00 01"));
        assertEquals("+221771110001", RegleCompte.normaliserTelephone("771110001"));
        assertEquals("+221771110001", RegleCompte.normaliserTelephone("221771110001"));
        assertEquals("+221771110001", RegleCompte.normaliserTelephone("00221 77 111 00 01"));
        assertEquals("+221771110001", RegleCompte.normaliserTelephone("+221-77-111-00-01"));
        assertEquals("+221771110001", RegleCompte.normaliserTelephone("  +221771110001  "));
    }

    @Test
    void unNumeroEtrangerGardeSonIndicatif() {
        assertEquals("+33612345678", RegleCompte.normaliserTelephone("+33 6 12 34 56 78"));
        assertEquals("+22507070707", RegleCompte.normaliserTelephone("+225 07 07 07 07"));
    }

    @Test
    void unNumeroInvalideNeSeNormalisePas() {
        assertNull(RegleCompte.normaliserTelephone(null));
        assertNull(RegleCompte.normaliserTelephone(""));
        assertNull(RegleCompte.normaliserTelephone("abc"));
        assertNull(RegleCompte.normaliserTelephone("12345"));
        assertNull(RegleCompte.normaliserTelephone("0771110001"));
        assertNull(RegleCompte.normaliserTelephone("77+1110001"));
        assertNull(RegleCompte.normaliserTelephone("+22177111000"));
        assertNull(RegleCompte.normaliserTelephone("+1234567890123456"));
    }

    @Test
    void lesMessagesDErreurDuTelephone() {
        assertNull(RegleCompte.erreurTelephone("+221 77 111 00 01"));
        assertNull(RegleCompte.erreurTelephone("771110001"));
        assertEquals("Obligatoire", RegleCompte.erreurTelephone(""));
        assertEquals("Obligatoire", RegleCompte.erreurTelephone(null));
        assertEquals("Chiffres uniquement", RegleCompte.erreurTelephone("77 abc 00 01"));
        assertEquals("Numéro trop court", RegleCompte.erreurTelephone("12345"));
        assertEquals("Numéro trop long", RegleCompte.erreurTelephone("+1234567890123456"));
        assertEquals("Format invalide (ex: +221 77 000 00 00)", RegleCompte.erreurTelephone("0771110001"));
    }

    @Test
    void lesEcrituresPossiblesDUnMemeNumero() {
        assertEquals(List.of("+221771110001", "771110001", "221771110001"),
                RegleCompte.variantesTelephone("+221771110001"));
        assertEquals(List.of("+33612345678"), RegleCompte.variantesTelephone("+33612345678"));
        assertTrue(RegleCompte.variantesTelephone(null).isEmpty());
    }

    @Test
    void deuxEcrituresDuMemeNumeroSontLeMemeNumero() {
        assertTrue(RegleCompte.memeNumero("771110001", "+221 77 111 00 01"));
        assertTrue(RegleCompte.memeNumero("+221771110001", "77 111 00 01"));
        assertFalse(RegleCompte.memeNumero("+221771110001", "+221771110002"));
        assertFalse(RegleCompte.memeNumero("+221771110001", "+33612345678"));
    }

    @Test
    void unAncienNumeroQuiNeSeNormalisePasEstComparePourDeVrai() {
        assertTrue(RegleCompte.memeNumero("12-34", " 12-34 "));
        assertFalse(RegleCompte.memeNumero("12-34", "+221771110001"));
        assertTrue(RegleCompte.memeNumero(null, null));
        assertFalse(RegleCompte.memeNumero(null, "+221771110001"));
    }

    // ── Mot de passe ────────────────────────────────────────────────

    @Test
    void unBonMotDePasseRespecteLesReglesDeLInscription() {
        assertNull(RegleCompte.erreurNouveauMotDePasse("Nouveau123", "Test1234"));
        assertNull(RegleCompte.erreurNouveauMotDePasse("Abcdefg1", null));
    }

    @Test
    void lesMessagesDErreurDuMotDePasse() {
        assertEquals("Mot de passe requis", RegleCompte.erreurNouveauMotDePasse(null, "x"));
        assertEquals("Mot de passe requis", RegleCompte.erreurNouveauMotDePasse("", "x"));
        assertEquals("Minimum 8 caractères", RegleCompte.erreurNouveauMotDePasse("Ab1", "x"));
        assertEquals("Au moins 1 majuscule", RegleCompte.erreurNouveauMotDePasse("abcdefg1", "x"));
        assertEquals("Au moins 1 chiffre", RegleCompte.erreurNouveauMotDePasse("Abcdefgh", "x"));
    }

    @Test
    void leNouveauMotDePasseDoitDifferer() {
        assertEquals("Le nouveau mot de passe doit être différent de l'ancien.",
                RegleCompte.erreurNouveauMotDePasse("Test1234", "Test1234"));
    }

    @Test
    void auDelaDe72OctetsOnRefuse() {
        String limite = "A1" + "b".repeat(70);
        assertEquals(72, limite.length());
        assertFalse(RegleCompte.tropLong(limite));
        assertNull(RegleCompte.erreurNouveauMotDePasse(limite, "x"));

        String trop = limite + "b";
        assertTrue(RegleCompte.tropLong(trop));
        assertEquals("Mot de passe trop long", RegleCompte.erreurNouveauMotDePasse(trop, "x"));

        // Un « é » compte pour 2 octets : 36 « é » + « A1 » = 74 octets.
        String accents = "A1" + "é".repeat(36);
        assertTrue(RegleCompte.tropLong(accents));
    }

    // ── Qui peut gérer ce profil ? ──────────────────────────────────

    @Test
    void leTitulaireGereSonProfil() {
        assertTrue(RegleCompte.peutGererProfil(false, true, "9", 9L));
    }

    @Test
    void unAutrePrestataireNeGerePasCeProfil() {
        assertFalse(RegleCompte.peutGererProfil(false, true, "9", 10L));
    }

    @Test
    void lAdministrateurGereTousLesProfils() {
        assertTrue(RegleCompte.peutGererProfil(true, false, "5", 10L));
    }

    @Test
    void ilFautLeBonRoleMemeAvecLeBonIdentifiant() {
        assertFalse(RegleCompte.peutGererProfil(false, false, "9", 9L));
    }

    @Test
    void sansIdentifiantOnRefuse() {
        assertFalse(RegleCompte.peutGererProfil(true, true, null, 9L));
        assertFalse(RegleCompte.peutGererProfil(true, true, "9", null));
    }
}