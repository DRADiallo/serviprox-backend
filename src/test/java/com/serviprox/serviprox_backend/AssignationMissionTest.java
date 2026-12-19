package com.serviprox.serviprox_backend;

import com.serviprox.serviprox_backend.service.AssignationMission;
import com.serviprox.serviprox_backend.service.AssignationMission.Decision;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * « Peut-on encore confier cette mission ? » : la règle de la couche 1, sans Spring ni base de données.
 * Les étapes sont celles que CommandeService fabrique à la création de la commande (ATTENTE_PAIEMENT avant la
 * livraison s'il y en a une, sinon avant CLOTUREE).
 */
class AssignationMissionTest {

    private static final String PRESSING =
            "[\"CREE\",\"CONFIRMEE\",\"collecte\",\"traitement\",\"ATTENTE_PAIEMENT\",\"livraison\",\"CLOTUREE\"]";
    private static final String REPARATION =
            "[\"CREE\",\"CONFIRMEE\",\"diagnostic\",\"reparation\",\"restitution\",\"ATTENTE_PAIEMENT\",\"CLOTUREE\"]";
    private static final String SOINS =
            "[\"CREE\",\"CONFIRMEE\",\"reservation\",\"intervention\",\"validation\",\"ATTENTE_PAIEMENT\",\"CLOTUREE\"]";

    private static Decision decider(String statut, String etapeCourante, String etapes, String etapeDuType) {
        return AssignationMission.verifier(statut, etapeCourante, etapes, etapeDuType);
    }

    // ═══════════════════════════════════════════════════════════
    // La collecte (pressing) : plus possible une fois la commande en traitement
    // ═══════════════════════════════════════════════════════════

    @Test
    void laCollecteSeConfieTantQueLaCommandeNEstPasEnTraitement() {
        assertTrue(decider("CREE", null, PRESSING, "collecte").autorisee());
        assertTrue(decider("CONFIRMEE", null, PRESSING, "collecte").autorisee());
        assertTrue(decider("EN_COURS", "collecte", PRESSING, "collecte").autorisee(),
                "à l'étape collecte elle-même : on peut encore changer d'agent");
    }

    @Test
    void laCollecteNeSeConfiePlusQuandLaCommandeEstEnTraitement() {
        Decision d = decider("EN_COURS", "traitement", PRESSING, "collecte");
        assertFalse(d.autorisee());
        assertEquals("la commande est déjà passée à l'étape « traitement »", d.motif());
        assertEquals("Plus possible : la commande est déjà passée à l'étape « traitement ».", d.pourLaTuile());
        assertEquals("« Collecte chez le client » n'est plus possible : "
                + "la commande est déjà passée à l'étape « traitement ».", d.pourLeRefus("Collecte chez le client"));
    }

    @Test
    void laCollecteNeSeConfiePlusAuPaiementNiEnLivraison() {
        Decision auPaiement = decider("ATTENTE_PAIEMENT", null, PRESSING, "collecte");
        assertFalse(auPaiement.autorisee());
        assertEquals("la commande est déjà passée à l'étape « attente de paiement »", auPaiement.motif());

        Decision enLivraison = decider("EN_COURS", "livraison", PRESSING, "collecte");
        assertFalse(enLivraison.autorisee());
        assertEquals("la commande est déjà passée à l'étape « livraison »", enLivraison.motif());
    }

    // ═══════════════════════════════════════════════════════════
    // La livraison : plus possible une fois la commande clôturée
    // ═══════════════════════════════════════════════════════════

    @Test
    void laLivraisonSeConfieAvantEtPendantLEtapeDeLivraison() {
        assertTrue(decider("CREE", null, PRESSING, "livraison").autorisee());
        assertTrue(decider("CONFIRMEE", null, PRESSING, "livraison").autorisee());
        assertTrue(decider("EN_COURS", "collecte", PRESSING, "livraison").autorisee());
        assertTrue(decider("EN_COURS", "traitement", PRESSING, "livraison").autorisee());
        assertTrue(decider("ATTENTE_PAIEMENT", null, PRESSING, "livraison").autorisee());
        assertTrue(decider("EN_COURS", "livraison", PRESSING, "livraison").autorisee());
    }

    @Test
    void laLivraisonNeSeConfiePlusQuandLaCommandeEstCloturee() {
        Decision d = decider("CLOTUREE", null, PRESSING, "livraison");
        assertFalse(d.autorisee());
        assertEquals("la commande est déjà clôturée", d.motif());
        assertEquals("Plus possible : la commande est déjà clôturée.", d.pourLaTuile());
        assertEquals("« Livraison au client » n'est plus possible : la commande est déjà clôturée.",
                d.pourLeRefus("Livraison au client"));
    }

    @Test
    void uneCommandeClotureeOuAnnuleeNAccepteAucuneMission() {
        for (String type : new String[] {"collecte", "livraison", "traitement", "", null}) {
            assertFalse(decider("CLOTUREE", null, PRESSING, type).autorisee(), "clôturée, type " + type);
            assertFalse(decider("ANNULEE", null, PRESSING, type).autorisee(), "annulée, type " + type);
        }
        assertEquals("la commande est annulée", decider("ANNULEE", null, PRESSING, "livraison").motif());
    }

    @Test
    void uneCommandeClotureeEstRefuseeMemeSansListeDEtapesLisible() {
        assertFalse(decider("CLOTUREE", null, null, "livraison").autorisee());
        assertFalse(decider("CLOTUREE", null, "pas du json", "livraison").autorisee());
        assertFalse(decider("ANNULEE", null, "[]", null).autorisee());
    }

    // ═══════════════════════════════════════════════════════════
    // La même règle pour les autres services : rien n'est écrit pour eux ici
    // ═══════════════════════════════════════════════════════════

    @Test
    void laReparationSuitSesPropresEtapes() {
        // PRISE_EN_CHARGE → diagnostic ; INTERVENTION_SITE → reparation ; RESTITUTION → restitution
        assertTrue(decider("EN_COURS", "diagnostic", REPARATION, "diagnostic").autorisee());
        assertFalse(decider("EN_COURS", "reparation", REPARATION, "diagnostic").autorisee());

        assertTrue(decider("EN_COURS", "diagnostic", REPARATION, "reparation").autorisee());
        assertTrue(decider("EN_COURS", "reparation", REPARATION, "reparation").autorisee());
        assertFalse(decider("EN_COURS", "restitution", REPARATION, "reparation").autorisee());

        assertTrue(decider("EN_COURS", "restitution", REPARATION, "restitution").autorisee());
        assertFalse(decider("ATTENTE_PAIEMENT", null, REPARATION, "restitution").autorisee(),
                "le paiement vient après la restitution");
        assertFalse(decider("CLOTUREE", null, REPARATION, "restitution").autorisee());
    }

    @Test
    void lesSoinsSuiventLeursPropresEtapes() {
        assertTrue(decider("CONFIRMEE", null, SOINS, "intervention").autorisee());
        assertTrue(decider("EN_COURS", "intervention", SOINS, "intervention").autorisee());
        Decision d = decider("EN_COURS", "validation", SOINS, "intervention");
        assertFalse(d.autorisee());
        assertEquals("la commande est déjà passée à l'étape « validation »", d.motif());
    }

    // ═══════════════════════════════════════════════════════════
    // Dans le doute, on ne bloque rien sur l'étape
    // ═══════════════════════════════════════════════════════════

    @Test
    void uneMissionSansEtapeNEstBloqueeQueParLaFinDeLaCommande() {
        assertTrue(decider("EN_COURS", "livraison", PRESSING, null).autorisee());
        assertTrue(decider("EN_COURS", "livraison", PRESSING, "").autorisee());
        assertTrue(decider("EN_COURS", "livraison", PRESSING, "   ").autorisee());
    }

    @Test
    void uneEtapeAbsenteDeLaCommandeNeBloquePas() {
        // le prestataire a ses propres étapes : « collecte » n'y existe pas
        String perso = "[\"CREE\",\"CONFIRMEE\",\"reception\",\"traitement\",\"ATTENTE_PAIEMENT\",\"CLOTUREE\"]";
        assertTrue(decider("EN_COURS", "traitement", perso, "collecte").autorisee());
    }

    @Test
    void uneListeIllisibleOuVideNeBloquePas() {
        assertTrue(decider("EN_COURS", "traitement", null, "collecte").autorisee());
        assertTrue(decider("EN_COURS", "traitement", "", "collecte").autorisee());
        assertTrue(decider("EN_COURS", "traitement", "pas du json", "collecte").autorisee());
        assertTrue(decider("EN_COURS", "traitement", "{\"a\":1}", "collecte").autorisee());
        assertTrue(decider("EN_COURS", "traitement", "[]", "collecte").autorisee());
    }

    @Test
    void uneEtapeCouranteInconnueNeBloquePas() {
        assertTrue(decider("EN_COURS", "autre-chose", PRESSING, "collecte").autorisee());
        assertTrue(decider("EN_COURS", null, PRESSING, "collecte").autorisee(),
                "EN_COURS sans étape courante : on ne sait pas où elle en est");
    }

    @Test
    void laCasseEtLesEspacesNeChangentPasLeVerdict() {
        assertFalse(decider(" en_cours ", " TRAITEMENT ", PRESSING, " Collecte ").autorisee());
        assertTrue(decider("en_cours", "COLLECTE", PRESSING, "collecte").autorisee());
        assertFalse(decider(" clotureE ", null, PRESSING, "livraison").autorisee());
    }

    @Test
    void pendantEnCoursLaPositionEstLEtapeCouranteMemeSiLaListeContientEnCours() {
        // même convention que CommandeService.avancer : EN_COURS + étape courante → c'est l'étape courante
        String bizarre = "[\"CREE\",\"EN_COURS\",\"collecte\",\"traitement\",\"CLOTUREE\"]";
        assertFalse(decider("EN_COURS", "traitement", bizarre, "collecte").autorisee());
        assertTrue(decider("EN_COURS", "collecte", bizarre, "collecte").autorisee());
    }

    @Test
    void toutNullNeBloquePas() {
        assertTrue(decider(null, null, (String) null, null).autorisee());
        assertTrue(AssignationMission.verifier(null, null, (List<String>) null, null).autorisee());
    }

    @Test
    void lesDeuxFormesDeLaRegleDonnentLeMemeVerdict() {
        List<String> liste = List.of("CREE", "CONFIRMEE", "collecte", "traitement", "ATTENTE_PAIEMENT",
                "livraison", "CLOTUREE");
        assertEquals(decider("EN_COURS", "traitement", PRESSING, "collecte"),
                AssignationMission.verifier("EN_COURS", "traitement", liste, "collecte"));
        assertEquals(decider("EN_COURS", "livraison", PRESSING, "collecte"),
                AssignationMission.verifier("EN_COURS", "livraison", liste, "collecte"));
        assertEquals(decider("CONFIRMEE", null, PRESSING, "livraison"),
                AssignationMission.verifier("CONFIRMEE", null, liste, "livraison"));
    }

    // ═══════════════════════════════════════════════════════════
    // Litige : la commande garde sa dernière étape connue
    // ═══════════════════════════════════════════════════════════

    @Test
    void enLitigeOnSeFieALaDerniereEtapeConnue() {
        // le client a signalé un problème après la livraison : on peut renvoyer un agent livrer, pas collecter
        assertTrue(decider("LITIGE", "livraison", PRESSING, "livraison").autorisee());
        assertFalse(decider("LITIGE", "livraison", PRESSING, "collecte").autorisee());
        // sans étape connue : on ne bloque pas
        assertTrue(decider("LITIGE", null, PRESSING, "collecte").autorisee());
    }

    // ═══════════════════════════════════════════════════════════
    // Les phrases
    // ═══════════════════════════════════════════════════════════

    @Test
    void lesPhrasesSontNullesQuandLaMissionEstPermise() {
        Decision oui = decider("EN_COURS", "collecte", PRESSING, "collecte");
        assertTrue(oui.autorisee());
        assertNull(oui.motif());
        assertNull(oui.pourLaTuile());
        assertNull(oui.pourLeRefus("Collecte chez le client"));
        assertEquals(Decision.oui(), oui);
    }

    @Test
    void sansLibelleLaPhraseDeRefusParleDeCetteMission() {
        Decision d = decider("CLOTUREE", null, PRESSING, "livraison");
        assertEquals("Cette mission n'est plus possible : la commande est déjà clôturée.", d.pourLeRefus(null));
        assertEquals("Cette mission n'est plus possible : la commande est déjà clôturée.", d.pourLeRefus("  "));
        assertEquals("« Livraison » n'est plus possible : la commande est déjà clôturée.", d.pourLeRefus(" Livraison "));
    }

    @Test
    void lesStatutsUniversselsSontDitEnFrancais() {
        String liste = "[\"CREE\",\"CONFIRMEE\",\"collecte\",\"CLOTUREE\"]";
        assertEquals("la commande est déjà passée à l'étape « commande confirmée »",
                decider("CONFIRMEE", null, liste, "CREE").motif());
    }
}