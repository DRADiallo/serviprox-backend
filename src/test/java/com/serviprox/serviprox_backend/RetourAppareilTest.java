package com.serviprox.serviprox_backend;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.serviprox.serviprox_backend.config.EtapesDefauts;
import com.serviprox.serviprox_backend.config.FichesDefauts;
import com.serviprox.serviprox_backend.config.MissionDefauts;
import com.serviprox.serviprox_backend.service.AssignationMission;
import com.serviprox.serviprox_backend.service.FichesConfig;
import com.serviprox.serviprox_backend.service.FichesConfig.Fiche;
import com.serviprox.serviprox_backend.service.LivraisonClient;
import com.serviprox.serviprox_backend.service.LivraisonClient.Option;
import com.serviprox.serviprox_backend.service.MissionConfig;
import com.serviprox.serviprox_backend.service.MissionConfig.TypeMission;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Retour de l'appareil (24/12) : la réparation rapporte l'appareil comme le pressing livre la commande.
 *
 * Le noyau (LivraisonClient, AssignationMission, FichesConfig) ne connaît AUCUN service : ces tests le branchent sur
 * les DONNÉES de départ de la réparation (missions, fiches, étapes) et vérifient que le même mécanisme s'en sert :
 * le client choisit avant de payer, la mission est assignable à l'agent, la fiche de réception s'ouvre au retour.
 */
class RetourAppareilTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static final String ATTENTE_PAIEMENT = "ATTENTE_PAIEMENT";

    /** Les étapes d'une commande de réparation créée avec les étapes de départ (service ou écran). */
    private static final List<String> ETAPES_DU_SERVICE =
            etapesDeLaCommande(List.of("diagnostic", "reparation", "livraison"));
    private static final List<String> ETAPES_DE_L_ECRAN =
            etapesDeLaCommande(List.of("DIAGNOSTIC", "DEVIS_ENVOYE", "EN_REPARATION", "EN_LIVRAISON"));
    /** Une commande créée AVANT le 24/12 avec les étapes de l'écran : rien ne suit le paiement. */
    private static final List<String> ETAPES_D_AVANT =
            etapesDeLaCommande(List.of("DIAGNOSTIC", "DEVIS_ENVOYE", "EN_REPARATION"));

    /**
     * La règle de CommandeService à la création d'une commande, recopiée ici pour la lire : CREE, CONFIRMEE, les
     * étapes du métier, CLOTUREE ; ATTENTE_PAIEMENT avant la première étape dont le nom contient « livraison »
     * (sinon à la fin).
     */
    private static List<String> etapesDeLaCommande(List<String> metier) {
        List<String> r = new ArrayList<>(List.of("CREE", "CONFIRMEE"));
        int livraison = -1;
        for (int i = 0; i < metier.size(); i++) {
            if (metier.get(i).toUpperCase().contains("LIVRAISON")) {
                livraison = i;
                break;
            }
        }
        if (livraison > 0) {
            r.addAll(metier.subList(0, livraison));
            r.add(ATTENTE_PAIEMENT);
            r.addAll(metier.subList(livraison, metier.size()));
        } else {
            r.addAll(metier);
            r.add(ATTENTE_PAIEMENT);
        }
        r.add("CLOTUREE");
        return r;
    }

    private static Optional<Option> optionDeLaReparation() {
        return LivraisonClient.option(MissionDefauts.REPARATION);
    }

    // ── Le client choisit, comme au pressing ─────────────────────

    @Test
    void laRestitutionEstAuChoixDuClient() {
        Option o = optionDeLaReparation().orElseThrow();
        assertEquals("RESTITUTION", o.code());
        assertEquals("Souhaitez-vous qu'on vous rapporte l'appareil à domicile ?", o.question());
        assertEquals("Oui, rapportez-moi l'appareil", o.reponseOui());
        assertEquals("Non, je viendrai le récupérer à l'atelier", o.reponseNon());
    }

    @Test
    void lePressingGardeSaLivraisonEtSesPhrases() {
        Option o = LivraisonClient.option(MissionDefauts.PRESSING).orElseThrow();
        assertEquals("LIVRAISON", o.code());
        assertEquals("Souhaitez-vous être livré à domicile ?", o.question());
        assertEquals("Oui, livrez-moi", o.reponseOui());
        assertEquals("Non, je viendrai récupérer ma commande", o.reponseNon());
    }

    @Test
    void lesSoinsNOntPasDeChoix() {
        assertTrue(LivraisonClient.option(MissionDefauts.SOINS).isEmpty());
    }

    @Test
    void lAncienneConfigurationDeLaReparationNeProposaitPasDeChoix() {
        // la version du lot précédent : la restitution n'était pas « optionClient »
        String avant = MissionDefauts.REPARATION
                .replace("\"optionClient\": true,", "")
                .replace("\"etapeCommande\": \"livraison\"", "\"etapeCommande\": \"restitution\"");
        assertFalse(avant.equals(MissionDefauts.REPARATION));
        assertTrue(LivraisonClient.option(avant).isEmpty());
    }

    // ── Une étape suit le paiement ───────────────────────────────

    @Test
    void apresLePaiementLaCommandeVaALaLivraison() {
        assertEquals(List.of("CREE", "CONFIRMEE", "diagnostic", "reparation", ATTENTE_PAIEMENT, "livraison", "CLOTUREE"),
                ETAPES_DU_SERVICE);
        assertEquals("livraison", LivraisonClient.etapeApresPaiement(ETAPES_DU_SERVICE));
        assertEquals("EN_LIVRAISON", LivraisonClient.etapeApresPaiement(ETAPES_DE_L_ECRAN));
    }

    @Test
    void uneCommandeDAvantLeRetourGardeSonComportement() {
        assertNull(LivraisonClient.etapeApresPaiement(ETAPES_D_AVANT),
                "rien ne suit le paiement : pas de choix, la commande est clôturée dès qu'il est fait");
    }

    @Test
    void leChoixExisteQuandLePrestataireTravailleAvecDesAgents() {
        Option o = optionDeLaReparation().orElseThrow();
        String apres = LivraisonClient.etapeApresPaiement(ETAPES_DU_SERVICE);
        assertTrue(LivraisonClient.possible(o, apres, true));
        assertTrue(LivraisonClient.possible(o, apres, null));
        assertFalse(LivraisonClient.possible(o, apres, false), "un réparateur « sans agent » ne rapporte pas l'appareil");
        assertFalse(LivraisonClient.possible(o, LivraisonClient.etapeApresPaiement(ETAPES_D_AVANT), true));
    }

    @Test
    void siLeClientDemandeLaLivraisonLaCommandeSeClotureParLePrestataire() {
        String json = jsonDe(ETAPES_DU_SERVICE);
        assertTrue(LivraisonClient.livraisonPrevue(true, json));
        assertFalse(LivraisonClient.livraisonPrevue(false, json), "retrait : clôturée dès le paiement");
        assertFalse(LivraisonClient.livraisonPrevue(null, json));
        assertFalse(LivraisonClient.livraisonPrevue(true, jsonDe(ETAPES_D_AVANT)));
        assertTrue(LivraisonClient.clotureReserveeAuClient(true, "CLOTUREE"));
    }

    private static String jsonDe(List<String> etapes) {
        try {
            return MAPPER.writeValueAsString(etapes);
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    // ── L'agent qui rapporte l'appareil ──────────────────────────

    @Test
    void laRestitutionEstRattacheeAUneEtapeDeLaReparation() {
        TypeMission resti = MissionConfig.depuisJson(MissionDefauts.REPARATION).type("RESTITUTION").orElseThrow();
        assertEquals("livraison", resti.etapeCommande());
        assertTrue(ETAPES_DU_SERVICE.contains(resti.etapeCommande()));
        assertEquals("RESTITUE", resti.etapes().get(resti.etapes().size() - 1).code());
    }

    @Test
    void laRestitutionResteAssignableJusquAuRetourPuisPlus() {
        String etape = MissionConfig.depuisJson(MissionDefauts.REPARATION).type("RESTITUTION").orElseThrow().etapeCommande();
        // pendant la réparation et au paiement : on peut la confier à l'avance
        assertTrue(AssignationMission.verifier("EN_COURS", "reparation", ETAPES_DU_SERVICE, etape).autorisee());
        assertTrue(AssignationMission.verifier(ATTENTE_PAIEMENT, null, ETAPES_DU_SERVICE, etape).autorisee());
        // payée, en livraison : c'est le moment
        assertTrue(AssignationMission.verifier("EN_COURS", "livraison", ETAPES_DU_SERVICE, etape).autorisee());
        // clôturée (retrait ou livraison faite) ou annulée : plus aucune mission
        assertFalse(AssignationMission.verifier("CLOTUREE", null, ETAPES_DU_SERVICE, etape).autorisee());
        assertFalse(AssignationMission.verifier("ANNULEE", null, ETAPES_DU_SERVICE, etape).autorisee());
    }

    @Test
    void lAssignationNeBloquePasUneCommandeDontLesEtapesSontCelleDeLEcran() {
        // l'étape de la mission (« livraison ») n'est pas dans la liste de l'écran (« EN_LIVRAISON ») :
        // dans le doute on ne bloque pas
        assertTrue(AssignationMission.verifier("EN_COURS", "EN_LIVRAISON", ETAPES_DE_L_ECRAN, "livraison").autorisee());
    }

    // ── La fiche de réception s'ouvre quand l'appareil revient ─────────

    private static Fiche reception() {
        return FichesConfig.depuisJson(FichesDefauts.REPARATION).fiche("RECEPTION").orElseThrow();
    }

    @Test
    void laReceptionSAttacheALaLivraisonQuandLaCommandeEnAUne() {
        assertEquals(Optional.of("livraison"), reception().etapeDans(ETAPES_DU_SERVICE));
        assertEquals(Optional.of("EN_LIVRAISON"), reception().etapeDans(ETAPES_DE_L_ECRAN));
    }

    @Test
    void laReceptionResteAuPaiementPourUneCommandeDAvant() {
        assertEquals(Optional.of(ATTENTE_PAIEMENT), reception().etapeDans(ETAPES_D_AVANT));
        assertEquals(Optional.of("restitution"),
                reception().etapeDans(List.of("CREE", "CONFIRMEE", "diagnostic", "reparation", "restitution",
                        ATTENTE_PAIEMENT, "CLOTUREE")));
    }

    @Test
    void leClientNeRemplitLaReceptionQuApresLePaiement() {
        Fiche f = reception();
        // en attente de paiement : la fiche s'applique mais le client ne l'a pas encore à remplir
        assertTrue(FichesConfig.situation(ETAPES_DU_SERVICE, ATTENTE_PAIEMENT, f).applicable());
        assertFalse(FichesConfig.situation(ETAPES_DU_SERVICE, ATTENTE_PAIEMENT, f).atteinte());
        // payée, l'appareil est rapporté : elle s'ouvre
        assertTrue(FichesConfig.situation(ETAPES_DU_SERVICE, "livraison", f).atteinte());
        // elle ne bloque pas le paiement
        assertTrue(FichesConfig.bloquantes(List.of(f), java.util.Set.of(), ETAPES_DU_SERVICE, ATTENTE_PAIEMENT).isEmpty());
        // elle demande le client avant de quitter la livraison
        assertEquals(1, FichesConfig.bloquantes(List.of(f), java.util.Set.of(), ETAPES_DU_SERVICE, "livraison").size());
    }

    @Test
    void uneCommandeDAvantNeChangePas() {
        Fiche f = reception();
        // avant le 24/12 : la fiche se remplissait au paiement
        assertEquals(1, FichesConfig.bloquantes(List.of(f), java.util.Set.of(), ETAPES_D_AVANT, ATTENTE_PAIEMENT).size());
    }

    // ── Les trois jeux de données parlent le même langage ──────────

    @Test
    void chaqueMissionDeLaReparationEstRattacheeAUneEtapeDuService() throws Exception {
        List<String> etapes = MAPPER.readValue(EtapesDefauts.REPARATION, new TypeReference<List<String>>() {
        });
        assertEquals(3, etapes.size());
        for (TypeMission t : MissionConfig.depuisJson(MissionDefauts.REPARATION).types()) {
            assertNotNull(t.etapeCommande(), t.code());
            boolean trouvee = false;
            for (String e : etapes) {
                if (FichesConfig.cle(e).equals(FichesConfig.cle(t.etapeCommande()))) {
                    trouvee = true;
                }
            }
            assertTrue(trouvee, "la mission " + t.code() + " vise l'étape « " + t.etapeCommande() + " », absente des étapes du service");
        }
    }

    @Test
    void chaqueFicheDeLaReparationVitDansLesEtapesDeDepart() {
        FichesConfig c = FichesConfig.depuisJson(FichesDefauts.REPARATION);
        List<String> etapesDuService = etapesDeLaCommande(List.of("diagnostic", "reparation", "livraison"));
        for (Fiche f : c.fiches()) {
            assertTrue(f.etapeDans(etapesDuService).isPresent(), "la fiche " + f.code() + " ne s'applique à aucune étape");
        }
    }


    @Test
    void laDerniereEtapeDUneMissionAuChoixDuClientLePrevientDeConfirmerLaReception() throws Exception {
        int missionsVues = 0;
        for (String defaut : List.of(MissionDefauts.PRESSING, MissionDefauts.REPARATION)) {
            for (JsonNode mission : MAPPER.readTree(defaut).path("missions")) {
                if (!mission.path("optionClient").asBoolean(false)) {
                    continue;
                }
                missionsVues++;
                JsonNode etapes = mission.path("etapes");
                JsonNode derniere = etapes.get(etapes.size() - 1);
                String code = mission.path("code").asText();
                assertEquals("CLIENT", derniere.path("notifie").asText(),
                        code + " : le client doit être prévenu, c'est lui qui confirme la réception");
                assertTrue(derniere.path("message").asText().contains("confirmez la réception"),
                        code + " : le message dit au client de confirmer la réception");
            }
        }
        assertEquals(2, missionsVues, "la livraison du pressing et la restitution de la réparation");
    }

    // ─────────────────────────────────────────────────────────────────────────────────────────
    // Les missions de la réparation écrites en base par le lot précédent (24/12, avant le retour de l'appareil)
    // ─────────────────────────────────────────────────────────────────────────────────────────

    /**
     * Le texte que le lot précédent a écrit en base pour la réparation, mot pour mot : la restitution n'était pas
     * encore au choix du client. Une base qui l'a gardé doit recevoir le retour de l'appareil au démarrage.
     */
    private static final String MISSIONS_DU_LOT_PRECEDENT = """
                    {
                      "modesLibres": ["Dépôt et récupération"],
                      "missions": [
                        {
                          "code": "PRISE_EN_CHARGE",
                          "libelle": "Prise en charge de l'équipement",
                          "icone": "outil",
                          "couleur": "ambre",
                          "etapeCommande": "diagnostic",
                          "avantBilan": true,
                          "modesDepot": ["Collecte domicile", "Collecte à domicile"],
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

    @Test
    void lesMissionsDuLotPrecedentSontRemplaceesParCellesDuRetour() {
        String mise = MissionDefauts.aCompleter("reparation", MISSIONS_DU_LOT_PRECEDENT);
        assertNotNull(mise, "ce texte a été livré tel quel : il doit être reconnu comme une ancienne version");
        assertEquals(MissionDefauts.REPARATION, mise);
        assertTrue(mise.contains("\"optionClient\": true"), "la restitution est au choix du client");
    }

    @Test
    void desMissionsModifieesParLAdminNeSontJamaisRemplacees() {
        String modifiee = MISSIONS_DU_LOT_PRECEDENT.replace("Prise en charge de l'équipement", "Ramassage chez le client");
        assertFalse(modifiee.equals(MISSIONS_DU_LOT_PRECEDENT), "le texte a bien été modifié pour ce test");
        assertNull(MissionDefauts.aCompleter("reparation", modifiee));
    }

    @Test
    void lesMissionsDuRetourNeSontPasRemplaceesUneDeuxiemeFois() {
        assertNull(MissionDefauts.aCompleter("reparation", MissionDefauts.REPARATION));
    }
}