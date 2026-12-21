package com.serviprox.serviprox_backend;

import com.serviprox.serviprox_backend.config.MissionDefauts;
import com.serviprox.serviprox_backend.service.MissionConfig;
import com.serviprox.serviprox_backend.service.MissionConfig.TypeMission;
import com.serviprox.serviprox_backend.service.PrealableBilan;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Une base qui a gardé la TOUTE PREMIÈRE configuration des missions (12/12) n'a pas la règle
 * « une mission terminée avant le bilan » : une commande en collecte à domicile avance alors sans que l'agent
 * ait collecté, et rien ne le dit. Le démarrage du serveur doit la mettre à jour.
 * Les deux textes ci-dessous sont ceux qui étaient écrits en base à l'époque, mot pour mot.
 * Les règles seules (sans Spring ni base de données) ; aucun test ne nomme un service autrement que par sa clé de configuration.
 */
class MissionDefautsAnciennesVersionsTest {

    private static final String PRESSING_12_12 = """
                    {
                      "missions": [
                        {
                          "code": "COLLECTE",
                          "libelle": "Collecte chez le client",
                          "icone": "domicile",
                          "couleur": "vert",
                          "etapeCommande": "collecte",
                          "consignes": "Vérifiez le contenu avec le client avant de partir, puis photographiez les articles.",
                          "etapes": [
                            { "code": "EN_ROUTE", "libelle": "Je pars chez le client", "cible": "CLIENT",
                              "notifie": "CLIENT", "message": "Votre agent est en route pour la collecte." },
                            { "code": "SUR_PLACE", "libelle": "Je suis arrivé chez le client", "cible": "CLIENT",
                              "arrivee": true },
                            { "code": "RECUPERE", "libelle": "J'ai récupéré les articles", "cible": "CLIENT",
                              "preuve": "COLLECTE_CLIENT", "preuveObligatoire": true },
                            { "code": "EN_ROUTE_ATELIER", "libelle": "Je pars vers l'atelier", "cible": "PRESTATAIRE" },
                            { "code": "REMIS", "libelle": "Articles remis au prestataire", "cible": "PRESTATAIRE",
                              "arrivee": true, "preuve": "RECEPTION_PRESTATAIRE",
                              "notifie": "PRESTATAIRE", "message": "Les articles collectés sont arrivés à l'atelier." }
                          ]
                        },
                        {
                          "code": "LIVRAISON",
                          "libelle": "Livraison au client",
                          "icone": "livraison",
                          "couleur": "bleu",
                          "etapeCommande": "livraison",
                          "consignes": "Remettez la commande au client et photographiez la remise.",
                          "etapes": [
                            { "code": "EN_ROUTE_ATELIER", "libelle": "Je pars chercher la commande", "cible": "PRESTATAIRE" },
                            { "code": "RECUPERE", "libelle": "J'ai récupéré la commande à l'atelier", "cible": "PRESTATAIRE",
                              "arrivee": true },
                            { "code": "EN_ROUTE", "libelle": "Je pars chez le client", "cible": "CLIENT",
                              "notifie": "CLIENT", "message": "Votre commande est en route." },
                            { "code": "SUR_PLACE", "libelle": "Je suis arrivé chez le client", "cible": "CLIENT",
                              "arrivee": true },
                            { "code": "LIVRE", "libelle": "Commande remise au client", "cible": "CLIENT",
                              "preuve": "LIVRAISON_CLIENT", "preuveObligatoire": true,
                              "notifie": "PRESTATAIRE", "message": "La commande a été remise au client." }
                          ]
                        }
                      ]
                    }
        """;

    private static final String REPARATION_12_12 = """
                    {
                      "missions": [
                        {
                          "code": "PRISE_EN_CHARGE",
                          "libelle": "Prise en charge de l'équipement",
                          "icone": "outil",
                          "couleur": "ambre",
                          "etapeCommande": "diagnostic",
                          "consignes": "Constatez l'état de l'appareil avec le client et photographiez-le avant de l'emporter.",
                          "etapes": [
                            { "code": "EN_ROUTE", "libelle": "Je pars chez le client", "cible": "CLIENT",
                              "notifie": "CLIENT", "message": "Le technicien est en route pour prendre votre équipement." },
                            { "code": "SUR_PLACE", "libelle": "Je suis arrivé chez le client", "cible": "CLIENT",
                              "arrivee": true },
                            { "code": "ETAT_CONSTATE", "libelle": "État de l'équipement constaté", "cible": "CLIENT",
                              "preuve": "AVANT_INTERVENTION", "preuveObligatoire": true },
                            { "code": "EN_ROUTE_ATELIER", "libelle": "Je pars vers l'atelier", "cible": "PRESTATAIRE" },
                            { "code": "REMIS", "libelle": "Équipement remis à l'atelier", "cible": "PRESTATAIRE",
                              "arrivee": true, "notifie": "PRESTATAIRE",
                              "message": "L'équipement du client est arrivé à l'atelier." }
                          ]
                        },
                        {
                          "code": "INTERVENTION_SITE",
                          "libelle": "Intervention sur site",
                          "icone": "outil",
                          "couleur": "violet",
                          "etapeCommande": "reparation",
                          "consignes": "Photographiez l'appareil avant et après l'intervention.",
                          "etapes": [
                            { "code": "EN_ROUTE", "libelle": "Je pars chez le client", "cible": "CLIENT",
                              "notifie": "CLIENT", "message": "Le technicien est en route." },
                            { "code": "SUR_PLACE", "libelle": "Je suis arrivé chez le client", "cible": "CLIENT",
                              "arrivee": true, "preuve": "AVANT_INTERVENTION" },
                            { "code": "INTERVENTION", "libelle": "Début de l'intervention", "cible": "CLIENT",
                              "chrono": true },
                            { "code": "TERMINEE", "libelle": "Intervention terminée", "cible": "CLIENT",
                              "preuve": "APRES_INTERVENTION", "preuveObligatoire": true,
                              "notifie": "PRESTATAIRE", "message": "L'intervention sur site est terminée." }
                          ]
                        },
                        {
                          "code": "RESTITUTION",
                          "libelle": "Restitution de l'équipement",
                          "icone": "livraison",
                          "couleur": "bleu",
                          "etapeCommande": "restitution",
                          "consignes": "Faites tester l'appareil par le client avant de le lui laisser.",
                          "etapes": [
                            { "code": "EN_ROUTE_ATELIER", "libelle": "Je pars chercher l'équipement", "cible": "PRESTATAIRE" },
                            { "code": "RECUPERE", "libelle": "J'ai récupéré l'équipement", "cible": "PRESTATAIRE",
                              "arrivee": true },
                            { "code": "EN_ROUTE", "libelle": "Je pars chez le client", "cible": "CLIENT",
                              "notifie": "CLIENT", "message": "Votre équipement réparé est en route." },
                            { "code": "SUR_PLACE", "libelle": "Je suis arrivé chez le client", "cible": "CLIENT",
                              "arrivee": true },
                            { "code": "RESTITUE", "libelle": "Équipement restitué au client", "cible": "CLIENT",
                              "preuve": "LIVRAISON_CLIENT", "preuveObligatoire": true,
                              "notifie": "PRESTATAIRE" }
                          ]
                        }
                      ]
                    }
        """;

    // ── Le défaut, tel qu'il se voyait ───────────────────────────

    @Test
    void laConfigurationDu12_12N_exigeAucuneMissionAvantLeBilan() {
        MissionConfig pressing = MissionConfig.depuisJson(PRESSING_12_12);
        MissionConfig reparation = MissionConfig.depuisJson(REPARATION_12_12);
        assertTrue(PrealableBilan.typeRequis(pressing, "Collecte domicile").isEmpty());
        assertTrue(PrealableBilan.typeRequis(reparation, "Collecte domicile").isEmpty());
        // la mission « Collecte chez le client » existe pourtant : c'est ce qui rend le défaut invisible à l'écran
        assertEquals("Collecte chez le client", pressing.typeOuNeutre("COLLECTE").libelle());
    }

    @Test
    void sansLaRegleUneCommandeAvanceMemeSiLAgentNAPasRepondu() {
        MissionConfig pressing = MissionConfig.depuisJson(PRESSING_12_12);
        TypeMission requis = PrealableBilan.typeRequis(pressing, "Collecte domicile").orElse(null);
        PrealableBilan.Etat etat = PrealableBilan.evaluer(requis, "EN_ATTENTE", "ibrahima diallo", true);
        assertFalse(etat.bloque(), "c'est le défaut constaté sur la commande n° 39");
    }

    // ── La mise à jour au démarrage ──────────────────────────────

    @Test
    void lePressingDu12_12EstMisAJourEtLaCollecteDevientObligatoire() {
        String maj = MissionDefauts.aCompleter("pressing", PRESSING_12_12);
        assertEquals(MissionDefauts.PRESSING, maj);

        MissionConfig apres = MissionConfig.depuisJson(maj);
        assertEquals("COLLECTE", PrealableBilan.typeRequis(apres, "Collecte domicile").orElseThrow().code());
        assertEquals("COLLECTE", PrealableBilan.typeRequis(apres, "Collecte à domicile").orElseThrow().code());
        assertEquals("COLLECTE", PrealableBilan.typeRequis(apres, "COLLECTE_DOMICILE").orElseThrow().code());
        assertTrue(PrealableBilan.typeRequis(apres, "Dépôt au pressing").isEmpty(), "sans collecte, le bilan reste libre");
    }

    @Test
    void apresLaMiseAJourLaCommandeNAvancePasTantQueLAgentNAPasTermine() {
        MissionConfig apres = MissionConfig.depuisJson(MissionDefauts.aCompleter("pressing", PRESSING_12_12));
        TypeMission requis = PrealableBilan.typeRequis(apres, "Collecte domicile").orElse(null);

        assertTrue(PrealableBilan.evaluer(requis, "EN_ATTENTE", "ibrahima diallo", true).bloque());
        assertTrue(PrealableBilan.evaluer(requis, "CONFIRMEE", "ibrahima diallo", true).bloque());
        assertTrue(PrealableBilan.evaluer(requis, "EN_COURS", "ibrahima diallo", true).bloque());
        assertTrue(PrealableBilan.evaluer(requis, null, null, true).bloque(), "aucun agent assigné : bloqué aussi");
        assertFalse(PrealableBilan.evaluer(requis, "TERMINEE", "ibrahima diallo", true).bloque());
    }

    @Test
    void laReparationDu12_12EstMiseAJourElleAussi() {
        String maj = MissionDefauts.aCompleter("reparation", REPARATION_12_12);
        assertEquals(MissionDefauts.REPARATION, maj);
        MissionConfig apres = MissionConfig.depuisJson(maj);
        assertEquals("PRISE_EN_CHARGE", PrealableBilan.typeRequis(apres, "Collecte domicile").orElseThrow().code());
    }

    @Test
    void laMiseAJourNeSeFaitQuUneFois() {
        String maj = MissionDefauts.aCompleter("pressing", PRESSING_12_12);
        assertNull(MissionDefauts.aCompleter("pressing", maj), "déjà à jour : rien à écrire au démarrage suivant");
        String majReparation = MissionDefauts.aCompleter("reparation", REPARATION_12_12);
        assertNull(MissionDefauts.aCompleter("reparation", majReparation));
    }

    @Test
    void lAncienTexteEstReconnuQuelleQueSoitLaMiseEnPage() {
        String compact = PRESSING_12_12.replaceAll("\\s+", " ");
        assertEquals(MissionDefauts.PRESSING, MissionDefauts.aCompleter("pressing", compact));
        assertEquals(MissionDefauts.PRESSING, MissionDefauts.aCompleter(" Pressing ", PRESSING_12_12));
    }

    // ── Ce qu'on ne touche jamais ────────────────────────────────

    @Test
    void uneConfigurationModifieeParLAdminNEstJamaisTouchee() {
        String modifiee = PRESSING_12_12.replace("Collecte chez le client", "Ramassage chez vous");
        assertNull(MissionDefauts.aCompleter("pressing", modifiee));
        String reparationModifiee = REPARATION_12_12.replace("Restitution de l'équipement", "Remise de l'appareil");
        assertNull(MissionDefauts.aCompleter("reparation", reparationModifiee));
    }

    @Test
    void uneAncienneVersionNeServPasAUnAutreService() {
        assertNull(MissionDefauts.aCompleter("reparation", PRESSING_12_12));
        assertNull(MissionDefauts.aCompleter("pressing", REPARATION_12_12));
        assertNull(MissionDefauts.aCompleter("soins", PRESSING_12_12));
        assertNull(MissionDefauts.aCompleter("jardinage", PRESSING_12_12));
        assertNull(MissionDefauts.aCompleter(null, PRESSING_12_12));
    }

    // ── Le journal de démarrage ──────────────────────────────────

    @Test
    void leDemarrageSaitQuelsServicesDoiventAvoirLaRegle() {
        assertTrue(MissionDefauts.regleAvantBilanAttendue("pressing"));
        assertTrue(MissionDefauts.regleAvantBilanAttendue(" Pressing "));
        assertTrue(MissionDefauts.regleAvantBilanAttendue("REPARATION"));
        assertFalse(MissionDefauts.regleAvantBilanAttendue("soins"));
        assertFalse(MissionDefauts.regleAvantBilanAttendue("jardinage"));
        assertFalse(MissionDefauts.regleAvantBilanAttendue(""));
        assertFalse(MissionDefauts.regleAvantBilanAttendue(null));
    }
}