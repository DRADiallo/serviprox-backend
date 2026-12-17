package com.serviprox.serviprox_backend;

import com.serviprox.serviprox_backend.service.DelaiReponse;
import com.serviprox.serviprox_backend.service.DelaiReponse.Verdict;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * « L'agent n'a pas répondu » : quand le prestataire peut-il confier la mission à un autre ?
 * Règle pure : aucune base, aucun Spring.
 */
class DelaiReponseTest {

    private static final LocalDateTime ENVOYEE = LocalDateTime.of(2026, 12, 17, 15, 0, 0);

    private static Verdict apres(long secondes, int delaiMinutes) {
        return DelaiReponse.evaluer("EN_ATTENTE", ENVOYEE, ENVOYEE.plusSeconds(secondes), delaiMinutes);
    }

    // ── Le délai ────────────────────────────────────────────────

    @Test
    void leDelaiParDefautEstDeCinqMinutes() {
        assertEquals(5, DelaiReponse.DELAI_PAR_DEFAUT);
        assertEquals(5, DelaiReponse.delaiValide(-1));
        assertEquals(5, DelaiReponse.delaiValide(DelaiReponse.DELAI_MAX + 1));
    }

    @Test
    void zeroEstUnDelaiValide() {
        assertEquals(0, DelaiReponse.delaiValide(0));
        assertEquals(1, DelaiReponse.delaiValide(1));
        assertEquals(DelaiReponse.DELAI_MAX, DelaiReponse.delaiValide(DelaiReponse.DELAI_MAX));
    }

    // ── Avant, pendant, après l'attente ─────────────────────────

    @Test
    void pendantLAttenteLaMissionNePeutPasEtreRetiree() {
        Verdict v = apres(0, 5);
        assertTrue(v.enAttente());
        assertFalse(v.retirable());
        assertEquals(0, v.minutesEcoulees());
        assertEquals(5, v.minutesRestantes());
    }

    @Test
    void uneSecondeAvantLaFinDeLAttenteIlResteUneMinute() {
        Verdict v = apres(299, 5);
        assertFalse(v.retirable());
        assertEquals(4, v.minutesEcoulees());
        assertEquals(1, v.minutesRestantes());
    }

    @Test
    void aLaFinDeLAttenteLaMissionPeutEtreRetiree() {
        Verdict v = apres(300, 5);
        assertTrue(v.enAttente());
        assertTrue(v.retirable());
        assertEquals(5, v.minutesEcoulees());
        assertEquals(0, v.minutesRestantes());
    }

    @Test
    void longtempsApresLaMissionResteRetirable() {
        Verdict v = apres(3 * 3600, 5);
        assertTrue(v.retirable());
        assertEquals(180, v.minutesEcoulees());
    }

    @Test
    void sansAttenteLaMissionPeutEtreRetireeToutDeSuite() {
        assertTrue(apres(0, 0).retirable());
        assertEquals(0, apres(0, 0).minutesRestantes());
    }

    @Test
    void unDelaiAbsurdeRedonneLeDelaiParDefaut() {
        assertFalse(apres(200, -7).retirable());
        assertTrue(apres(300, -7).retirable());
    }

    // ── Quand la règle ne s'applique pas ────────────────────────

    @Test
    void uneMissionDejaRepondueNEstJamaisRetiree() {
        for (String statut : new String[] {"CONFIRMEE", "EN_COURS", "TERMINEE", "REFUSEE"}) {
            Verdict v = DelaiReponse.evaluer(statut, ENVOYEE, ENVOYEE.plusHours(5), 5);
            assertFalse(v.enAttente(), statut);
            assertFalse(v.retirable(), statut);
        }
    }

    @Test
    void lesMajusculesEtLesEspacesNeComptentPas() {
        assertTrue(DelaiReponse.evaluer(" en_attente ", ENVOYEE, ENVOYEE.plusMinutes(10), 5).retirable());
    }

    @Test
    void sansStatutLaMissionEstEnAttente() {
        assertTrue(DelaiReponse.evaluer(null, ENVOYEE, ENVOYEE.plusMinutes(10), 5).retirable());
        assertTrue(DelaiReponse.evaluer("  ", ENVOYEE, ENVOYEE.plusMinutes(10), 5).retirable());
    }

    // ── Dates douteuses ─────────────────────────────────────────

    @Test
    void uneDateDansLeFuturNeDonneJamaisUnTempsNegatif() {
        Verdict v = DelaiReponse.evaluer("EN_ATTENTE", ENVOYEE.plusMinutes(3), ENVOYEE, 5);
        assertEquals(0, v.minutesEcoulees());
        assertFalse(v.retirable());
        assertEquals(5, v.minutesRestantes());
    }

    @Test
    void sansDateOnNePeutPasProuverQueLaMissionEstRecente() {
        Verdict v = DelaiReponse.evaluer("EN_ATTENTE", null, ENVOYEE, 5);
        assertTrue(v.enAttente());
        assertTrue(v.retirable());
        assertEquals(-1, v.minutesEcoulees());
    }

    // ── Les phrases ─────────────────────────────────────────────

    @Test
    void laPhraseDeRefusDitCombienDeTempsAttendre() {
        assertEquals("Moussa Diallo a été prévenu il y a 2 min : attendez encore 3 min "
                        + "avant de confier la mission à un autre agent, ou appelez-le.",
                DelaiReponse.messageTropTot("Moussa Diallo", apres(130, 5)));
    }

    @Test
    void laPhraseDeRefusSaitDireALInstant() {
        assertEquals("L'agent a été prévenu à l'instant : attendez encore 5 min "
                        + "avant de confier la mission à un autre agent, ou appelez-le.",
                DelaiReponse.messageTropTot("  ", apres(10, 5)));
    }

    @Test
    void laPhraseDuMemeAgent() {
        assertEquals("Moussa Diallo a déjà cette mission et n'a pas encore répondu : "
                        + "choisissez un autre agent, ou appelez-le.",
                DelaiReponse.messageMemeAgent("Moussa Diallo"));
        assertEquals("Cet agent a déjà cette mission et n'a pas encore répondu : "
                        + "choisissez un autre agent, ou appelez-le.",
                DelaiReponse.messageMemeAgent(null));
    }

    @Test
    void unCodeDeMissionDeviendUnLibelleLisible() {
        assertEquals("Collecte", DelaiReponse.libelleDepuisCode("COLLECTE"));
        assertEquals("Prise en charge", DelaiReponse.libelleDepuisCode("PRISE_EN_CHARGE"));
        assertEquals("Intervention domicile", DelaiReponse.libelleDepuisCode(" intervention-domicile "));
        assertEquals("Mission", DelaiReponse.libelleDepuisCode(null));
        assertEquals("Mission", DelaiReponse.libelleDepuisCode(" "));
    }
}