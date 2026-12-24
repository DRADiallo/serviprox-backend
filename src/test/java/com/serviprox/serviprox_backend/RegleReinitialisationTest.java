package com.serviprox.serviprox_backend;

import com.serviprox.serviprox_backend.enums.RoleUtilisateur;
import com.serviprox.serviprox_backend.service.RegleReinitialisation;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * « Mot de passe oublié » : le code à 6 chiffres, sa durée de vie, les essais, le délai entre deux demandes,
 * qui peut réinitialiser, et la forme de la demande.
 * Règles pures : aucune base, aucun Spring, l'heure est toujours passée en paramètre.
 */
class RegleReinitialisationTest {

    private static final LocalDateTime T0 = LocalDateTime.of(2026, 12, 24, 16, 0, 0);

    // ── Les chiffres qui décident de la sécurité ────────────────────

    @Test
    void lesReglesDuCodeSontCellesAnnoncees() {
        assertEquals(6, RegleReinitialisation.LONGUEUR_CODE);
        assertEquals(10, RegleReinitialisation.VALIDITE_MINUTES);
        assertEquals(5, RegleReinitialisation.ESSAIS_MAX);
        assertEquals(60, RegleReinitialisation.ATTENTE_SECONDES);
        assertEquals(5, RegleReinitialisation.DEMANDES_MAX_PAR_HEURE);
    }

    @Test
    void lesTroisMessagesSontDifferentsEtNonVides() {
        String demande = RegleReinitialisation.MESSAGE_DEMANDE;
        String refuse = RegleReinitialisation.MESSAGE_CODE_REFUSE;
        String succes = RegleReinitialisation.MESSAGE_SUCCES;
        assertFalse(demande.isEmpty() || refuse.isEmpty() || succes.isEmpty());
        assertNotEquals(demande, refuse);
        assertNotEquals(demande, succes);
        assertNotEquals(refuse, succes);
    }

    // ── Le code ─────────────────────────────────────────────────────

    @Test
    void leCodeGardeSesZerosDeTete() {
        assertEquals("000000", RegleReinitialisation.formaterCode(0));
        assertEquals("000042", RegleReinitialisation.formaterCode(42));
        assertEquals("012345", RegleReinitialisation.formaterCode(12345));
        assertEquals("123456", RegleReinitialisation.formaterCode(123456));
        assertEquals("999999", RegleReinitialisation.formaterCode(999999));
    }

    @Test
    void toutCodeFormateAExactementSixChiffres() {
        int[] tirages = {0, 1, 9, 10, 99, 100, 999, 1000, 9999, 10000, 99999, 100000, 500000, 999999};
        for (int tirage : tirages) {
            String code = RegleReinitialisation.formaterCode(tirage);
            assertEquals(6, code.length());
            assertTrue(RegleReinitialisation.codeAuBonFormat(code), code);
        }
    }

    @Test
    void unCodeAuBonFormatEstFaitDeSixChiffresEtRienDAutre() {
        assertTrue(RegleReinitialisation.codeAuBonFormat("123456"));
        assertTrue(RegleReinitialisation.codeAuBonFormat("000042"));
        assertFalse(RegleReinitialisation.codeAuBonFormat(null));
        assertFalse(RegleReinitialisation.codeAuBonFormat(""));
        assertFalse(RegleReinitialisation.codeAuBonFormat("12345"));
        assertFalse(RegleReinitialisation.codeAuBonFormat("1234567"));
        assertFalse(RegleReinitialisation.codeAuBonFormat("12345a"));
        assertFalse(RegleReinitialisation.codeAuBonFormat("12 456"));
        assertFalse(RegleReinitialisation.codeAuBonFormat(" 12345"));
        assertFalse(RegleReinitialisation.codeAuBonFormat("12345\n"));
        assertFalse(RegleReinitialisation.codeAuBonFormat("-12345"));
        assertFalse(RegleReinitialisation.codeAuBonFormat("+12345"));
        // chiffres arabes (٠١٢٣٤٥) : ce ne sont pas des chiffres 0 à 9
        assertFalse(RegleReinitialisation.codeAuBonFormat("\u0661\u0662\u0663\u0664\u0665\u0666"));
    }

    // ── Le temps ────────────────────────────────────────────────────

    @Test
    void leCodeExpireDixMinutesApresSaCreation() {
        assertEquals(T0.plusMinutes(10), RegleReinitialisation.expirationDepuis(T0));
    }

    @Test
    void unCodeEstEncoreBonALaSecondeExacteDeSonExpiration() {
        LocalDateTime expire = T0.plusMinutes(10);
        assertFalse(RegleReinitialisation.expire(expire, T0));
        assertFalse(RegleReinitialisation.expire(expire, expire.minusSeconds(1)));
        assertFalse(RegleReinitialisation.expire(expire, expire));
        assertTrue(RegleReinitialisation.expire(expire, expire.plusSeconds(1)));
        assertTrue(RegleReinitialisation.expire(expire, expire.plusHours(1)));
    }

    @Test
    void ilFautAttendreSoixanteSecondesEntreDeuxDemandes() {
        assertTrue(RegleReinitialisation.tropRecent(T0, T0));
        assertTrue(RegleReinitialisation.tropRecent(T0, T0.plusSeconds(30)));
        assertTrue(RegleReinitialisation.tropRecent(T0, T0.plusSeconds(59)));
        assertFalse(RegleReinitialisation.tropRecent(T0, T0.plusSeconds(60)));
        assertFalse(RegleReinitialisation.tropRecent(T0, T0.plusSeconds(61)));
        assertFalse(RegleReinitialisation.tropRecent(T0, T0.plusHours(2)));
    }

    // ── Les essais et le plafond ────────────────────────────────────

    @Test
    void apresCinqEssaisFauxLeCodeEstMort() {
        for (int essais = 0; essais < 5; essais++) {
            assertFalse(RegleReinitialisation.essaisEpuises(essais), "essais = " + essais);
        }
        assertTrue(RegleReinitialisation.essaisEpuises(5));
        assertTrue(RegleReinitialisation.essaisEpuises(6));
        assertTrue(RegleReinitialisation.essaisEpuises(100));
    }

    @Test
    void auPlusCinqDemandesParHeure() {
        for (long demandes = 0; demandes < 5; demandes++) {
            assertFalse(RegleReinitialisation.plafondAtteint(demandes), "demandes = " + demandes);
        }
        assertTrue(RegleReinitialisation.plafondAtteint(5));
        assertTrue(RegleReinitialisation.plafondAtteint(6));
        assertTrue(RegleReinitialisation.plafondAtteint(1000));
    }

    // ── Qui peut réinitialiser ──────────────────────────────────────

    @Test
    void seulsLesClientsEtLesPrestatairesPeuventReinitialiser() {
        assertTrue(RegleReinitialisation.roleAutorise(RoleUtilisateur.CLIENT));
        assertTrue(RegleReinitialisation.roleAutorise(RoleUtilisateur.PRESTATAIRE));
        assertFalse(RegleReinitialisation.roleAutorise(RoleUtilisateur.LIVREUR));
        assertFalse(RegleReinitialisation.roleAutorise(RoleUtilisateur.ADMIN));
        assertFalse(RegleReinitialisation.roleAutorise(null));
    }

    // ── La forme de la demande ──────────────────────────────────────

    @Test
    void uneAdresseEmailDoitAvoirUneForme() {
        assertNull(RegleReinitialisation.erreurEmail("repar@test.com"));
        assertNull(RegleReinitialisation.erreurEmail("a@b"));
        assertNull(RegleReinitialisation.erreurEmail("prenom.nom+tag@exemple.sn"));
        assertEquals("Email requis", RegleReinitialisation.erreurEmail(null));
        assertEquals("Email invalide", RegleReinitialisation.erreurEmail("sans-arobase"));
        assertEquals("Email invalide", RegleReinitialisation.erreurEmail("@test.com"));
        assertEquals("Email invalide", RegleReinitialisation.erreurEmail("nom@"));
        assertEquals("Email invalide", RegleReinitialisation.erreurEmail("a@@b.com"));
        assertEquals("Email invalide", RegleReinitialisation.erreurEmail("a@b@c.com"));
        assertEquals("Email invalide", RegleReinitialisation.erreurEmail("a b@c.com"));
        assertEquals("Email invalide", RegleReinitialisation.erreurEmail("a".repeat(250) + "@b.com"));
    }

    @Test
    void laDemandeVerifieLEmailPuisLeTelephone() {
        assertNull(RegleReinitialisation.erreurDemande("repar@test.com", "771110001"));
        assertNull(RegleReinitialisation.erreurDemande("repar@test.com", "+221 77 111 00 01"));
        assertEquals("Email invalide", RegleReinitialisation.erreurDemande("repar", "771110001"));
        assertEquals("Email requis", RegleReinitialisation.erreurDemande(null, "771110001"));
        assertEquals("Obligatoire", RegleReinitialisation.erreurDemande("repar@test.com", null));
        assertEquals("Chiffres uniquement", RegleReinitialisation.erreurDemande("repar@test.com", "abc"));
        assertEquals("Numéro trop court", RegleReinitialisation.erreurDemande("repar@test.com", "1234"));
        // l'e-mail est vérifié en premier
        assertEquals("Email requis", RegleReinitialisation.erreurDemande(null, null));
    }
}