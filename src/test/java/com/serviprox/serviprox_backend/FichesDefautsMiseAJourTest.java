package com.serviprox.serviprox_backend;

import com.serviprox.serviprox_backend.config.FichesDefauts;
import com.serviprox.serviprox_backend.service.FichesConfig;
import com.serviprox.serviprox_backend.service.FichesConfig.Fiche;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Réparation (24/12) : le DIAGNOSTIC se fait dès que le réparateur a l'appareil en main (que le client l'ait déposé
 * ou qu'un agent l'ait collecté), donc AVANT le devis. La fiche passe de l'étape « diagnostic » à l'étape « CREE ».
 *
 * Une base qui a gardé la fiche de départ d'avant le 24/12 doit être mise à jour au démarrage ; une fiche modifiée
 * par l'administrateur ne l'est jamais. Les règles seules (sans Spring ni base de données).
 */
class FichesDefautsMiseAJourTest {

    /** La fiche de départ de la réparation telle qu'elle était écrite en base avant le 24/12, mot pour mot. */
    private static final String REPARATION_AVANT_24_12 = """
            {"fiches":[
              {"code":"DEMANDE","etape":"CREE","titre":"Votre demande",
               "description":"Décrivez l'appareil et la panne pour que le réparateur prépare son intervention.",
               "icone":"demande","couleur":"bleu","acteur":"CLIENT","bloquante":true,
               "champs":[
                 {"code":"categorieAppareil","label":"Type d'appareil","type":"LIST","requis":true,
                  "valeurs":["Téléphone / tablette","Ordinateur","Électroménager","Télévision / audio","Autre"]},
                 {"code":"marqueModele","label":"Marque et modèle","type":"TEXT"},
                 {"code":"descriptionPanne","label":"Description de la panne","type":"TEXT","requis":true,
                  "lignes":3,"aide":"Que se passe-t-il ? Depuis quand ?"},
                 {"code":"urgence","label":"Urgence","type":"LIST",
                  "valeurs":["Pas pressé","Dans la semaine","Urgent (sous 48 h)"]},
                 {"code":"lieuIntervention","label":"Où réparer ?","type":"LIST","requis":true,
                  "valeurs":["En atelier (je dépose l'appareil)","Sur site (le technicien vient chez moi)"],
                  "adresseSi":["Sur site (le technicien vient chez moi)"]}
               ]},
              {"code":"DIAGNOSTIC","etape":"diagnostic","titre":"Diagnostic",
               "description":"Ce que le réparateur a constaté et ce qu'il propose.",
               "icone":"diagnostic","couleur":"ambre","acteur":"PRESTATAIRE","visiblePar":["CLIENT","PRESTATAIRE"],
               "bloquante":true,"notifie":"CLIENT","message":"Le diagnostic de votre appareil est disponible.",
               "preuve":"AVANT_INTERVENTION",
               "champs":[
                 {"code":"constat","label":"Problème constaté","type":"TEXT","requis":true,"lignes":3},
                 {"code":"reparable","label":"Réparation possible ?","type":"LIST","requis":true,
                  "valeurs":["Oui","Non","À confirmer"]},
                 {"code":"travauxPrevus","label":"Travaux et pièces à prévoir","type":"TEXT","lignes":3},
                 {"code":"coutEstime","label":"Coût estimé","type":"NUMBER","unite":"FCFA","min":0},
                 {"code":"delaiJours","label":"Délai estimé","type":"NUMBER","unite":"jours","min":0,"max":365,"entier":true}
               ]},
              {"code":"COMPTE_RENDU","etape":["reparation","EN_REPARATION"],"titre":"Compte rendu de réparation",
               "description":"Ce qui a été fait, avec la photo du résultat.",
               "icone":"outil","couleur":"vert","acteur":"PRESTATAIRE",
               "bloquante":true,"notifie":"CLIENT","message":"La réparation est terminée : un compte rendu est disponible.",
               "preuve":"APRES_INTERVENTION",
               "champs":[
                 {"code":"travauxRealises","label":"Travaux réalisés","type":"TEXT","requis":true,"lignes":3},
                 {"code":"piecesRemplacees","label":"Pièces remplacées","type":"TEXT","lignes":2},
                 {"code":"testFinal","label":"Test final","type":"LIST","requis":true,
                  "valeurs":["Fonctionne normalement","Fonctionne avec une réserve","Ne fonctionne pas"]},
                 {"code":"garantieJours","label":"Garantie","type":"NUMBER","unite":"jours","min":0,"max":365,"entier":true}
               ]},
              {"code":"RECEPTION","etape":["restitution","ATTENTE_PAIEMENT"],"titre":"Réception de l'appareil",
               "description":"Vérifiez l'appareil rendu avant de régler.",
               "icone":"reception","couleur":"violet","acteur":"CLIENT",
               "bloquante":true,"notifie":"PRESTATAIRE","message":"Le client a rempli la fiche de réception de l'appareil.",
               "champs":[
                 {"code":"conforme","label":"L'appareil fonctionne-t-il ?","type":"LIST","requis":true,
                  "valeurs":["Oui, tout est conforme","Oui, avec une remarque","Non, un problème subsiste"]},
                 {"code":"note","label":"Votre note","type":"NOTE"},
                 {"code":"commentaire","label":"Commentaire","type":"TEXT","lignes":3}
               ]}
            ]}
            """;

    /** La fiche de départ de la réparation telle qu'elle était écrite en base après le lot « diagnostic avant le devis » (24/12), mot pour mot. */
    private static final String REPARATION_AVANT_LE_RETOUR = """
            {"fiches":[
              {"code":"DEMANDE","etape":"CREE","titre":"Votre demande",
               "description":"Décrivez l'appareil et la panne pour que le réparateur prépare son intervention.",
               "icone":"demande","couleur":"bleu","acteur":"CLIENT","bloquante":true,
               "champs":[
                 {"code":"categorieAppareil","label":"Type d'appareil","type":"LIST","requis":true,
                  "valeurs":["Téléphone / tablette","Ordinateur","Électroménager","Télévision / audio","Autre"]},
                 {"code":"marqueModele","label":"Marque et modèle","type":"TEXT"},
                 {"code":"descriptionPanne","label":"Description de la panne","type":"TEXT","requis":true,
                  "lignes":3,"aide":"Que se passe-t-il ? Depuis quand ?"},
                 {"code":"urgence","label":"Urgence","type":"LIST",
                  "valeurs":["Pas pressé","Dans la semaine","Urgent (sous 48 h)"]},
                 {"code":"lieuIntervention","label":"Où réparer ?","type":"LIST","requis":true,
                  "valeurs":["À l'atelier","Sur site (le technicien vient chez moi)"],
                  "adresseSi":["Sur site (le technicien vient chez moi)"]}
               ]},
              {"code":"DIAGNOSTIC","etape":"CREE","titre":"Diagnostic",
               "description":"Ce que le réparateur constate en recevant l'appareil et ce qu'il propose. Le devis s'ouvre juste après.",
               "icone":"diagnostic","couleur":"ambre","acteur":"PRESTATAIRE","visiblePar":["CLIENT","PRESTATAIRE"],
               "bloquante":true,"notifie":"CLIENT","message":"Le diagnostic de votre appareil est disponible.",
               "preuve":"AVANT_INTERVENTION","preuveObligatoire":true,
               "champs":[
                 {"code":"constat","label":"Problème constaté","type":"TEXT","requis":true,"lignes":3},
                 {"code":"reparable","label":"Réparation possible ?","type":"LIST","requis":true,
                  "valeurs":["Oui","Non","À confirmer"]},
                 {"code":"travauxPrevus","label":"Travaux et pièces à prévoir","type":"TEXT","lignes":3},
                 {"code":"delaiJours","label":"Délai estimé","type":"NUMBER","unite":"jours","min":0,"max":365,"entier":true}
               ]},
              {"code":"COMPTE_RENDU","etape":["reparation","EN_REPARATION"],"titre":"Compte rendu de réparation",
               "description":"Ce qui a été fait, avec la photo du résultat.",
               "icone":"outil","couleur":"vert","acteur":"PRESTATAIRE",
               "bloquante":true,"notifie":"CLIENT","message":"La réparation est terminée : un compte rendu est disponible.",
               "preuve":"APRES_INTERVENTION",
               "champs":[
                 {"code":"travauxRealises","label":"Travaux réalisés","type":"TEXT","requis":true,"lignes":3},
                 {"code":"piecesRemplacees","label":"Pièces remplacées","type":"TEXT","lignes":2},
                 {"code":"testFinal","label":"Test final","type":"LIST","requis":true,
                  "valeurs":["Fonctionne normalement","Fonctionne avec une réserve","Ne fonctionne pas"]},
                 {"code":"garantieJours","label":"Garantie","type":"NUMBER","unite":"jours","min":0,"max":365,"entier":true}
               ]},
              {"code":"RECEPTION","etape":["restitution","ATTENTE_PAIEMENT"],"titre":"Réception de l'appareil",
               "description":"Vérifiez l'appareil rendu avant de régler.",
               "icone":"reception","couleur":"violet","acteur":"CLIENT",
               "bloquante":true,"notifie":"PRESTATAIRE","message":"Le client a rempli la fiche de réception de l'appareil.",
               "champs":[
                 {"code":"conforme","label":"L'appareil fonctionne-t-il ?","type":"LIST","requis":true,
                  "valeurs":["Oui, tout est conforme","Oui, avec une remarque","Non, un problème subsiste"]},
                 {"code":"note","label":"Votre note","type":"NOTE"},
                 {"code":"commentaire","label":"Commentaire","type":"TEXT","lignes":3}
               ]}
            ]}
            """;

    private static final List<String> ETAPES_REPARATION =
            List.of("CREE", "CONFIRMEE", "diagnostic", "reparation", "restitution", "ATTENTE_PAIEMENT", "CLOTUREE");

    private static List<String> codes(List<Fiche> fiches) {
        List<String> r = new ArrayList<>();
        for (Fiche f : fiches) {
            r.add(f.code());
        }
        return r;
    }

    // ── La mise à jour au démarrage ──────────────────────────────

    @Test
    void laReparationDAvantLe24_12SeTrouvaitApresLeDevis() {
        FichesConfig avant = FichesConfig.depuisJson(REPARATION_AVANT_24_12);
        assertEquals("diagnostic", avant.fiche("DIAGNOSTIC").orElseThrow().etape());
        assertFalse(avant.fiche("DIAGNOSTIC").orElseThrow().preuveObligatoire());
        assertTrue(avant.fiche("DIAGNOSTIC").orElseThrow().champ("coutEstime").isPresent());
    }

    @Test
    void laReparationDAvantLe24_12EstMiseAJour() {
        String maj = FichesDefauts.aCompleter("reparation", REPARATION_AVANT_24_12);
        assertEquals(FichesDefauts.REPARATION, maj);

        FichesConfig apres = FichesConfig.depuisJson(maj);
        Fiche diagnostic = apres.fiche("DIAGNOSTIC").orElseThrow();
        assertEquals("CREE", diagnostic.etape());
        assertTrue(diagnostic.preuveObligatoire());
        assertTrue(diagnostic.champ("coutEstime").isEmpty());
        assertEquals(List.of("À l'atelier", "Sur site (le technicien vient chez moi)"),
                apres.fiche("DEMANDE").orElseThrow().champ("lieuIntervention").orElseThrow().valeurs());
    }

    @Test
    void laMiseAJourNeSeFaitQuUneFois() {
        String maj = FichesDefauts.aCompleter("reparation", REPARATION_AVANT_24_12);
        assertNull(FichesDefauts.aCompleter("reparation", maj), "déjà à jour : rien à écrire au démarrage suivant");
        assertNull(FichesDefauts.aCompleter(" REPARATION ", FichesDefauts.REPARATION));
    }

    @Test
    void lAncienTexteEstReconnuQuelleQueSoitLaMiseEnPage() {
        String compact = REPARATION_AVANT_24_12.replaceAll("\\s+", " ");
        assertEquals(FichesDefauts.REPARATION, FichesDefauts.aCompleter("reparation", compact));
        assertEquals(FichesDefauts.REPARATION, FichesDefauts.aCompleter("Réparation", REPARATION_AVANT_24_12));
    }

    @Test
    void uneConfigurationModifieeParLAdminNEstJamaisTouchee() {
        String modifiee = REPARATION_AVANT_24_12.replace("Compte rendu de réparation", "Rapport du technicien");
        assertFalse(modifiee.equals(REPARATION_AVANT_24_12));
        assertNull(FichesDefauts.aCompleter("reparation", modifiee));
        assertNull(FichesDefauts.aCompleter("reparation", "{\"fiches\":[]}"));
        assertNull(FichesDefauts.aCompleter("reparation", "n'importe quoi"));
    }

    @Test
    void uneConfigurationVideReçoitLaVersionActuelle() {
        assertEquals(FichesDefauts.REPARATION, FichesDefauts.aCompleter("reparation", null));
        assertEquals(FichesDefauts.REPARATION, FichesDefauts.aCompleter("reparation", ""));
        assertEquals(FichesDefauts.REPARATION, FichesDefauts.aCompleter("reparation", "  "));
    }

    @Test
    void uneAncienneVersionNeSertPasAUnAutreService() {
        assertNull(FichesDefauts.aCompleter("soins", REPARATION_AVANT_24_12));
        assertNull(FichesDefauts.aCompleter("pressing", REPARATION_AVANT_24_12));
        assertNull(FichesDefauts.aCompleter("jardinage", REPARATION_AVANT_24_12));
        assertNull(FichesDefauts.aCompleter(null, REPARATION_AVANT_24_12));
    }

    // ── Le parcours que cette fiche commande ─────────────────────

    @Test
    void leDiagnosticBloqueLaSortieDeLaCreationTantQuIlNEstPasFait() {
        FichesConfig c = FichesConfig.depuisJson(FichesDefauts.REPARATION);
        // la demande du client est faite, le diagnostic pas encore : le bouton du réparateur ouvre le diagnostic
        assertEquals(List.of("DIAGNOSTIC"),
                codes(FichesConfig.bloquantes(c.fiches(), Set.of("DEMANDE"), ETAPES_REPARATION, "CREE")));
        // fait : le devis peut s'ouvrir
        assertTrue(FichesConfig.bloquantes(c.fiches(), Set.of("DEMANDE", "DIAGNOSTIC"), ETAPES_REPARATION, "CREE").isEmpty());
        // plus loin dans la commande, plus rien du diagnostic ne bloque
        assertTrue(FichesConfig.bloquantes(c.fiches(), Set.of("DEMANDE"), ETAPES_REPARATION, "CONFIRMEE").isEmpty());
        assertTrue(FichesConfig.bloquantes(c.fiches(), Set.of("DEMANDE"), ETAPES_REPARATION, "diagnostic").isEmpty());
    }

    @Test
    void leClientNeRemplitQueSaDemandeALaCommande() {
        FichesConfig c = FichesConfig.depuisJson(FichesDefauts.REPARATION);
        List<String> proposeesAuClient = new ArrayList<>();
        for (Fiche f : c.fiches()) {
            if ("CLIENT".equals(f.acteur()) && "CREE".equals(f.etape())) {
                proposeesAuClient.add(f.code());
            }
        }
        assertEquals(List.of("DEMANDE"), proposeesAuClient, "le diagnostic est celui du réparateur : jamais demandé au client");
    }

    @Test
    void leDiagnosticEstVisibleDuClientEtLePrevientQuandIlEstPret() {
        Fiche d = FichesConfig.depuisJson(FichesDefauts.REPARATION).fiche("DIAGNOSTIC").orElseThrow();
        assertEquals("PRESTATAIRE", d.acteur());
        assertEquals(List.of("CLIENT", "PRESTATAIRE"), d.visiblePar());
        assertEquals("CLIENT", d.notifie());
        assertEquals("AVANT_INTERVENTION", d.preuve());
    }

    @Test
    void lesSoinsNeSontPasTouches() {
        assertNull(FichesDefauts.aCompleter("soins", FichesDefauts.SOINS));
        assertEquals(List.of("DEMANDE", "RENDEZ_VOUS", "COMPTE_RENDU", "VALIDATION"),
                codes(FichesConfig.depuisJson(FichesDefauts.SOINS).fiches()));
    }

    // ── Le retour de l'appareil (24/12) ──────────────────────────

    @Test
    void laReceptionDuLotPrecedentEtaitAttacheeAuPaiement() {
        Fiche avant = FichesConfig.depuisJson(REPARATION_AVANT_LE_RETOUR).fiche("RECEPTION").orElseThrow();
        assertEquals(List.of("restitution", "ATTENTE_PAIEMENT"), avant.etapes());
        assertEquals("Vérifiez l'appareil rendu avant de régler.", avant.description());
    }

    @Test
    void laReparationDuLotPrecedentEstMiseAJourPourLeRetourDeLAppareil() {
        String maj = FichesDefauts.aCompleter("reparation", REPARATION_AVANT_LE_RETOUR);
        assertEquals(FichesDefauts.REPARATION, maj);
        Fiche reception = FichesConfig.depuisJson(maj).fiche("RECEPTION").orElseThrow();
        assertEquals(List.of("livraison", "EN_LIVRAISON", "restitution", "ATTENTE_PAIEMENT"), reception.etapes());
        assertEquals("Vérifiez l'appareil qui vous est rendu.", reception.description());
        assertTrue(reception.bloquante());
    }

    @Test
    void laMiseAJourDuRetourNeSeFaitQuUneFois() {
        String maj = FichesDefauts.aCompleter("reparation", REPARATION_AVANT_LE_RETOUR);
        assertNull(FichesDefauts.aCompleter("reparation", maj));
        assertNull(FichesDefauts.aCompleter("reparation", FichesDefauts.REPARATION));
    }

    @Test
    void lAncienneVersionDuLotPrecedentEstReconnueQuelleQueSoitLaMiseEnPage() {
        String compact = REPARATION_AVANT_LE_RETOUR.replaceAll("\\s+", " ");
        assertEquals(FichesDefauts.REPARATION, FichesDefauts.aCompleter("reparation", compact));
    }

    @Test
    void uneReparationDuLotPrecedentModifieeParLAdminNEstPasTouchee() {
        String modifiee = REPARATION_AVANT_LE_RETOUR.replace("Réception de l'appareil", "Contrôle à la remise");
        assertFalse(modifiee.equals(REPARATION_AVANT_LE_RETOUR));
        assertNull(FichesDefauts.aCompleter("reparation", modifiee));
    }

    @Test
    void lesDeuxAnciennesVersionsSontMisesAJourVersLaMemeCible() {
        assertEquals(FichesDefauts.aCompleter("reparation", REPARATION_AVANT_24_12),
                FichesDefauts.aCompleter("reparation", REPARATION_AVANT_LE_RETOUR));
    }
}