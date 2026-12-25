package com.serviprox.serviprox_backend;

import com.serviprox.serviprox_backend.config.EtapesDefauts;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Retour de l'appareil (24/12) : la dernière étape de la réparation s'appelle « livraison », pour que le paiement
 * vienne AVANT le retour et que le client choisisse « on me rapporte l'appareil » ou « je viens le chercher ».
 *
 * Les règles seules (sans Spring ni base de données) : quelles anciennes listes d'étapes sont mises à jour au
 * démarrage, et lesquelles ne sont JAMAIS touchées.
 */
class EtapesDefautsTest {

    private static final String SERVICE_AVANT = "[\"diagnostic\",\"reparation\",\"restitution\"]";
    private static final String ECRAN_AVANT = "[\"DIAGNOSTIC\",\"DEVIS_ENVOYE\",\"EN_REPARATION\"]";

    // ── Les étapes du service ────────────────────────────────────

    @Test
    void lAncienneListeDuServiceReçoitLEtapeDeLivraison() {
        assertEquals("[\"diagnostic\",\"reparation\",\"livraison\"]", EtapesDefauts.aCompleter("reparation", SERVICE_AVANT));
        assertEquals(EtapesDefauts.REPARATION, EtapesDefauts.aCompleter("reparation", SERVICE_AVANT));
    }

    @Test
    void laMiseEnPageDeLAncienneListeNeComptePas() {
        assertEquals(EtapesDefauts.REPARATION,
                EtapesDefauts.aCompleter("reparation", "[ \"diagnostic\" , \"reparation\",\n \"restitution\" ]"));
    }

    @Test
    void leNomDuServiceEstReconnuQuelleQueSoitSonEcriture() {
        assertEquals(EtapesDefauts.REPARATION, EtapesDefauts.aCompleter("REPARATION", SERVICE_AVANT));
        assertEquals(EtapesDefauts.REPARATION, EtapesDefauts.aCompleter(" Réparation ", SERVICE_AVANT));
    }

    @Test
    void uneListeEnMajusculesRestePrestataire() {
        assertEquals("[\"DIAGNOSTIC\",\"REPARATION\",\"EN_LIVRAISON\"]",
                EtapesDefauts.aCompleter("reparation", "[\"DIAGNOSTIC\",\"REPARATION\",\"RESTITUTION\"]"));
    }

    // ── Les étapes du prestataire ────────────────────────────────

    @Test
    void lesEtapesProposeesParLEcranReçoiventLEtapeDeLivraison() {
        assertEquals("[\"DIAGNOSTIC\",\"DEVIS_ENVOYE\",\"EN_REPARATION\",\"EN_LIVRAISON\"]",
                EtapesDefauts.aCompleter("reparation", ECRAN_AVANT));
    }

    @Test
    void lEcritureDesEtapesDeLEcranNeCompteQueParLeNom() {
        assertEquals("[\"diagnostic\",\"devis envoyé\",\"En réparation\",\"EN_LIVRAISON\"]",
                EtapesDefauts.aCompleter("reparation", "[\"diagnostic\",\"devis envoyé\",\"En réparation\"]"));
    }

    // ── Jamais deux fois, jamais ce qui a été écrit autrement ───────

    @Test
    void laMiseAJourNeSeFaitQuUneFois() {
        for (String avant : new String[]{SERVICE_AVANT, ECRAN_AVANT}) {
            String apres = EtapesDefauts.aCompleter("reparation", avant);
            assertNull(EtapesDefauts.aCompleter("reparation", apres), "déjà à jour : rien à écrire au démarrage suivant");
        }
        assertNull(EtapesDefauts.aCompleter("reparation", EtapesDefauts.REPARATION));
    }

    @Test
    void uneListeQuiAUneEtapeDeLivraisonEstLaisseeTelleQuelle() {
        assertNull(EtapesDefauts.aCompleter("reparation", "[\"DIAGNOSTIC\",\"EN_LIVRAISON\"]"));
        assertNull(EtapesDefauts.aCompleter("reparation", "[\"diagnostic\",\"Livraison à domicile\"]"));
        assertNull(EtapesDefauts.aCompleter("reparation", "[\"livraison\"]"));
    }

    @Test
    void uneListeEcriteParLePrestataireOuLAdminNEstJamaisTouchee() {
        assertNull(EtapesDefauts.aCompleter("reparation", "[\"DIAGNOSTIC\",\"EN_REPARATION\"]"));
        assertNull(EtapesDefauts.aCompleter("reparation", "[\"diagnostic\",\"reparation\"]"));
        assertNull(EtapesDefauts.aCompleter("reparation", "[\"DIAGNOSTIC\",\"DEVIS_ENVOYE\",\"EN_REPARATION\",\"TEST\"]"));
        assertNull(EtapesDefauts.aCompleter("reparation", "[\"EN_REPARATION\",\"DIAGNOSTIC\",\"DEVIS_ENVOYE\"]"),
                "même étapes dans un autre ordre : écrit par quelqu'un, pas la liste de départ");
        assertNull(EtapesDefauts.aCompleter("reparation", "[\"diagnostic\",\"reparation\",\"restitution\",\"suivi\"]"));
    }

    @Test
    void unTexteIllisibleOuVideNEstPasUneListe() {
        assertNull(EtapesDefauts.aCompleter("reparation", null));
        assertNull(EtapesDefauts.aCompleter("reparation", ""));
        assertNull(EtapesDefauts.aCompleter("reparation", "   "));
        assertNull(EtapesDefauts.aCompleter("reparation", "[]"));
        assertNull(EtapesDefauts.aCompleter("reparation", "n'importe quoi"));
        assertNull(EtapesDefauts.aCompleter("reparation", "{\"etapes\":[\"diagnostic\"]}"));
        assertNull(EtapesDefauts.aCompleter("reparation", "[\"diagnostic\",null,\"restitution\"]"));
        assertNull(EtapesDefauts.aCompleter("reparation", "[\"diagnostic\",\"reparation\",null,\"restitution\"]"),
                "une liste avec un trou n'est pas la liste de départ");
        assertNull(EtapesDefauts.aCompleter("reparation", "[\"diagnostic\",3,\"restitution\"]"));
    }

    // ── Les autres services ──────────────────────────────────────

    @Test
    void lesAutresServicesNeSontJamaisTouches() {
        assertNull(EtapesDefauts.aCompleter("pressing", SERVICE_AVANT));
        assertNull(EtapesDefauts.aCompleter("soins", SERVICE_AVANT));
        assertNull(EtapesDefauts.aCompleter("pressing", "[\"collecte\",\"traitement\",\"livraison\"]"));
        assertNull(EtapesDefauts.aCompleter("jardinage", ECRAN_AVANT));
        assertNull(EtapesDefauts.aCompleter("", ECRAN_AVANT));
        assertNull(EtapesDefauts.aCompleter(null, ECRAN_AVANT));
    }

    // ── Dire pourquoi un prestataire n'a pas le choix ───────────────

    @Test
    void ilYADeuxSortesDeListesSansEtapeDeRetour() {
        assertTrue(EtapesDefauts.sansEtapeDeRetour("reparation", "[\"DIAGNOSTIC\",\"EN_REPARATION\"]"));
        assertTrue(EtapesDefauts.sansEtapeDeRetour("reparation", SERVICE_AVANT),
                "avant la mise à jour : pas d'étape de livraison");
    }

    @Test
    void uneListeAvecLivraisonOuUnAutreServiceNeSontPasSignales() {
        assertFalse(EtapesDefauts.sansEtapeDeRetour("reparation", EtapesDefauts.REPARATION));
        assertFalse(EtapesDefauts.sansEtapeDeRetour("reparation", "[\"DIAGNOSTIC\",\"EN_LIVRAISON\"]"));
        assertFalse(EtapesDefauts.sansEtapeDeRetour("pressing", "[\"collecte\",\"traitement\"]"));
        assertFalse(EtapesDefauts.sansEtapeDeRetour("reparation", null));
        assertFalse(EtapesDefauts.sansEtapeDeRetour("reparation", ""));
        assertFalse(EtapesDefauts.sansEtapeDeRetour("reparation", "[]"));
        assertFalse(EtapesDefauts.sansEtapeDeRetour("reparation", "pas du json"));
        assertFalse(EtapesDefauts.sansEtapeDeRetour(null, "[\"DIAGNOSTIC\"]"));
    }

    // ── Les étapes de départ elles-mêmes ─────────────────────────

    @Test
    void lesEtapesDeDepartFinissentParLaLivraison() {
        assertEquals("[\"diagnostic\",\"reparation\",\"livraison\"]", EtapesDefauts.REPARATION);
        assertFalse(EtapesDefauts.REPARATION.toLowerCase().contains("restitution"));
    }
}