package com.serviprox.serviprox_backend;

import com.serviprox.serviprox_backend.config.MissionDefauts;
import com.serviprox.serviprox_backend.service.MissionConfig;
import com.serviprox.serviprox_backend.service.MissionConfig.Etape;
import com.serviprox.serviprox_backend.service.MissionConfig.TypeMission;
import com.serviprox.serviprox_backend.service.MissionProgression;
import com.serviprox.serviprox_backend.service.MissionProgression.Resultat;
import com.serviprox.serviprox_backend.service.MissionProgression.Verdict;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Progression d'une mission : mêmes règles pour tous les services, étapes lues de la
 * Couche 2. Aucune base, aucun Spring.
 */
class MissionProgressionTest {

    private static final TypeMission COLLECTE =
            MissionConfig.depuisJson(MissionDefauts.PRESSING).type("COLLECTE").get();
    private static final TypeMission SOIN =
            MissionConfig.depuisJson(MissionDefauts.SOINS).type("INTERVENTION_DOMICILE").get();

    private static Verdict valider(String statut, String derniere, String demande, boolean preuve) {
        return MissionProgression.valider(statut, COLLECTE, derniere, demande, preuve);
    }

    private static void refuse(Verdict v, String fragmentDuMessage) {
        assertEquals(Resultat.REFUSE, v.resultat());
        assertFalse(v.autorise());
        assertTrue(v.message().contains(fragmentDuMessage),
                "message attendu avec « " + fragmentDuMessage + " » mais : " + v.message());
    }

    // ── Prochaine étape, fin, statut ────────────────────────────

    @Test
    void sansEtapeValideeLaPremiereEstProposee() {
        assertEquals("EN_ROUTE", MissionProgression.prochaine(COLLECTE, null).code());
        assertEquals("EN_ROUTE", MissionProgression.prochaine(COLLECTE, "").code());
        assertEquals("EN_ROUTE", MissionProgression.prochaine(COLLECTE, "  ").code());
    }

    @Test
    void apresUneEtapeLaSuivanteEstProposee() {
        assertEquals("SUR_PLACE", MissionProgression.prochaine(COLLECTE, "EN_ROUTE").code());
        assertEquals("RECUPERE", MissionProgression.prochaine(COLLECTE, "sur_place").code());
        assertEquals("REMIS", MissionProgression.prochaine(COLLECTE, "EN_ROUTE_ATELIER").code());
    }

    @Test
    void apresLaDerniereEtapeRienNEstPropose() {
        assertNull(MissionProgression.prochaine(COLLECTE, "REMIS"));
    }

    @Test
    void etapeInconnueEquivautAAucuneEtapeFaite() {
        assertEquals(-1, MissionProgression.indexDerniere(COLLECTE, "FANTOME"));
        assertEquals("EN_ROUTE", MissionProgression.prochaine(COLLECTE, "FANTOME").code());
    }

    @Test
    void typeNulOuSansEtape() {
        assertNull(MissionProgression.prochaine(null, null));
        assertEquals(-1, MissionProgression.indexDerniere(null, "X"));
        assertFalse(MissionProgression.estTerminee(null, "X"));
    }

    @Test
    void seuleLaDerniereEtapeTermine() {
        assertFalse(MissionProgression.estTerminee(COLLECTE, null));
        assertFalse(MissionProgression.estTerminee(COLLECTE, "RECUPERE"));
        assertTrue(MissionProgression.estTerminee(COLLECTE, "REMIS"));
        assertTrue(MissionProgression.estTerminee(COLLECTE, "remis"));
    }

    @Test
    void statutApresValidation() {
        assertEquals("EN_COURS", MissionProgression.statutApres(COLLECTE, "EN_ROUTE"));
        assertEquals("EN_COURS", MissionProgression.statutApres(COLLECTE, "EN_ROUTE_ATELIER"));
        assertEquals("TERMINEE", MissionProgression.statutApres(COLLECTE, "REMIS"));
        assertEquals("TERMINEE", MissionProgression.statutApres(SOIN, "PRESTATION_TERMINEE"));
        assertEquals("EN_COURS", MissionProgression.statutApres(SOIN, "PRESTATION"));
        assertEquals("EN_COURS", MissionProgression.statutApres(null, "X"));
    }

    // ── Validation d'une étape ──────────────────────────────────

    @Test
    void premiereEtapeValidableUneFoisLaMissionAcceptee() {
        assertEquals(Resultat.OK, valider("CONFIRMEE", null, "EN_ROUTE", false).resultat());
        assertEquals(Resultat.OK, valider("confirmee", null, "en_route", false).resultat());
        assertEquals(Resultat.OK, valider("EN_COURS", "EN_ROUTE", "SUR_PLACE", false).resultat());
    }

    @Test
    void missionNonAccepteeRefusee() {
        refuse(valider("EN_ATTENTE", null, "EN_ROUTE", false), "Acceptez d'abord");
        refuse(valider(null, null, "EN_ROUTE", false), "Acceptez d'abord");
        refuse(valider("", null, "EN_ROUTE", false), "Acceptez d'abord");
    }

    @Test
    void missionRefuseeOuTermineeOuInconnueRefusee() {
        refuse(valider("REFUSEE", null, "EN_ROUTE", false), "refusée");
        refuse(valider("TERMINEE", "REMIS", "EN_ROUTE", false), "déjà terminée");
        refuse(valider("BIZARRE", null, "EN_ROUTE", false), "BIZARRE");
    }

    @Test
    void pasDeSautNiDeRetour() {
        Verdict saut = valider("EN_COURS", "EN_ROUTE", "RECUPERE", true);
        refuse(saut, "Validez d'abord");
        assertTrue(saut.message().contains("Je suis arrivé chez le client"),
                "le message nomme l'étape attendue : " + saut.message());
        refuse(valider("EN_COURS", "RECUPERE", "SUR_PLACE", false), "Validez d'abord");
    }

    @Test
    void etapeInconnueOuManquanteRefusee() {
        refuse(valider("EN_COURS", "EN_ROUTE", "DECOLLAGE", false), "Étape inconnue");
        refuse(valider("EN_COURS", "EN_ROUTE", "", false), "Étape manquante");
        refuse(valider("EN_COURS", "EN_ROUTE", null, false), "Étape manquante");
        refuse(valider("EN_COURS", "EN_ROUTE", "   ", false), "Étape manquante");
    }

    @Test
    void doubleToucherNEstPasUneErreur() {
        assertEquals(Resultat.DEJA_FAIT, valider("EN_COURS", "EN_ROUTE", "EN_ROUTE", false).resultat());
        assertEquals(Resultat.DEJA_FAIT, valider("EN_COURS", "EN_ROUTE", "en_route", false).resultat());
        assertTrue(valider("EN_COURS", "EN_ROUTE", "EN_ROUTE", false).autorise());
        // même une fois la mission terminée, redemander la dernière étape est un double toucher
        assertEquals(Resultat.DEJA_FAIT, valider("TERMINEE", "REMIS", "REMIS", false).resultat());
    }

    @Test
    void etapeAPreuveObligatoireExigeLaPreuve() {
        refuse(valider("EN_COURS", "SUR_PLACE", "RECUPERE", false), "preuve");
        assertEquals(Resultat.OK, valider("EN_COURS", "SUR_PLACE", "RECUPERE", true).resultat());
    }

    @Test
    void preuveInutileQuandElleNEstPasObligatoire() {
        assertEquals(Resultat.OK, valider("EN_COURS", "RECUPERE", "EN_ROUTE_ATELIER", false).resultat());
        // REMIS a une preuve (RECEPTION_PRESTATAIRE) mais facultative
        assertEquals(Resultat.OK, valider("EN_COURS", "EN_ROUTE_ATELIER", "REMIS", false).resultat());
    }

    @Test
    void toutesLesEtapesDejaValideesRefuseUneAutreEtape() {
        refuse(valider("EN_COURS", "REMIS", "EN_ROUTE", false), "Toutes les étapes");
    }

    @Test
    void typeNulRefuse() {
        Verdict v = MissionProgression.valider("EN_COURS", null, null, "X", false);
        refuse(v, "aucune étape");
    }

    // ── Parcours complets, sans if sur le type de service ───────

    private static void parcourir(TypeMission type) {
        String derniere = null;
        for (Etape e : type.etapes()) {
            Verdict v = MissionProgression.valider("CONFIRMEE", type, derniere, e.code(), true);
            assertEquals(Resultat.OK, v.resultat(), type.code() + "/" + e.code() + " : " + v.message());
            assertNotNull(MissionProgression.statutApres(type, e.code()));
            derniere = e.code();
        }
        assertTrue(MissionProgression.estTerminee(type, derniere));
        assertEquals("TERMINEE", MissionProgression.statutApres(type, derniere));
        assertNull(MissionProgression.prochaine(type, derniere));
    }

    @Test
    void chaqueMissionDesTroisServicesSeParcourtEtapeParEtape() {
        for (String json : new String[]{MissionDefauts.PRESSING, MissionDefauts.REPARATION, MissionDefauts.SOINS}) {
            for (TypeMission t : MissionConfig.depuisJson(json).types()) {
                parcourir(t);
            }
        }
    }

    @Test
    void laMissionNeutreSeParcourtAussi() {
        parcourir(MissionConfig.neutre("INCONNUE"));
    }

    @Test
    void unNouveauServiceNaitSeulementDeSaConfiguration() {
        // Un service qui n'existe pas dans le code : jardinage. Rien à programmer.
        TypeMission tonte = MissionConfig.depuisJson("{\"missions\":[{\"code\":\"TONTE\",\"etapes\":["
                + "{\"code\":\"ARRIVEE\",\"cible\":\"CLIENT\"},"
                + "{\"code\":\"AVANT\",\"preuve\":\"AVANT_INTERVENTION\",\"preuveObligatoire\":true},"
                + "{\"code\":\"FIN\",\"preuve\":\"APRES_INTERVENTION\",\"preuveObligatoire\":true}]}]}").type("TONTE").get();
        refuse(MissionProgression.valider("CONFIRMEE", tonte, "ARRIVEE", "AVANT", false), "preuve");
        parcourir(tonte);
    }
}