package com.serviprox.serviprox_backend.config;

import com.serviprox.serviprox_backend.service.FichesConfig;

/**
 * ═══════════════════════════════════════════════════════════════════
 * COUCHE 2 — les fiches de départ de la réparation et des soins
 * ═══════════════════════════════════════════════════════════════════
 *
 * Ce sont des DONNÉES (du JSON), pas du comportement : l'administrateur peut les modifier ou en écrire
 * pour un nouveau service (ConfigurationService.fichesEtapes) sans toucher au code. Le noyau
 * (FichesConfig, FicheEtapeService) ne sait rien de « panne » ni de « soin » : il lit ce JSON.
 *
 * Le pressing n'a aucune fiche : son constat de quantité et son bilan suffisent.
 *
 * Étapes de la commande (voir CommandeService) :
 *   réparation  CREE → CONFIRMEE → diagnostic → reparation → restitution → ATTENTE_PAIEMENT → CLOTUREE
 *   soins       CREE → CONFIRMEE → reservation → intervention → validation → ATTENTE_PAIEMENT → CLOTUREE
 * Une fiche peut citer plusieurs noms d'étape (« etape »: ["reparation","EN_REPARATION"]) : le
 * prestataire choisit librement le nom de ses étapes, la fiche s'accroche au premier nom que la commande
 * possède.
 */
public final class FichesDefauts {

    private FichesDefauts() {
    }

    public static final String REPARATION = """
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

    public static final String SOINS = """
            {"fiches":[
              {"code":"DEMANDE","etape":"CREE","titre":"Votre demande",
               "description":"Quel soin, quand, et où : le prestataire confirmera le rendez-vous.",
               "icone":"demande","couleur":"bleu","acteur":"CLIENT","bloquante":true,
               "agenda":{"date":"dateRdv","heure":"heureRdv","duree":"dureeMinutes"},
               "champs":[
                 {"code":"typeSoin","label":"Type de soin","type":"LIST","requis":true,
                  "valeurs":["Massage bien-être","Soin du visage","Coiffure à domicile","Aide à la toilette","Accompagnement","Autre"]},
                 {"code":"dateRdv","label":"Date souhaitée","type":"DATE","requis":true,"futur":true},
                 {"code":"heureRdv","label":"Heure souhaitée","type":"TIME","requis":true},
                 {"code":"dureeMinutes","label":"Durée prévue","type":"DUREE","requis":true,"min":30,"max":480,"pas":30},
                 {"code":"lieuIntervention","label":"Lieu","type":"LIST","requis":true,
                  "valeurs":["À domicile","Au salon"],"adresseSi":["À domicile"]},
                 {"code":"precisions","label":"Précisions","type":"TEXT","lignes":3}
               ]},
              {"code":"RENDEZ_VOUS","etape":["reservation","PLANIFIEE"],"titre":"Rendez-vous",
               "description":"Confirmez la date, l'heure et la personne qui interviendra.",
               "icone":"rdv","couleur":"ambre","acteur":"PRESTATAIRE",
               "bloquante":true,"notifie":"CLIENT","message":"Votre rendez-vous est confirmé.",
               "agenda":{"date":"dateRdv","heure":"heureRdv","duree":"dureeMinutes"},
               "champs":[
                 {"code":"dateRdv","label":"Date","type":"DATE","requis":true,"futur":true,"copieDe":"DEMANDE.dateRdv"},
                 {"code":"heureRdv","label":"Heure","type":"TIME","requis":true,"copieDe":"DEMANDE.heureRdv"},
                 {"code":"dureeMinutes","label":"Durée","type":"DUREE","requis":true,"min":30,"max":480,"pas":30,
                  "copieDe":"DEMANDE.dureeMinutes"},
                 {"code":"intervenant","label":"Intervenant(e)","type":"TEXT","requis":true},
                 {"code":"consignes","label":"Consignes pour le client","type":"TEXT","lignes":3}
               ]},
              {"code":"COMPTE_RENDU","etape":["intervention","EN_INTERVENTION"],"titre":"Compte rendu de la prestation",
               "description":"Comment la prestation s'est déroulée.",
               "icone":"soin","couleur":"vert","acteur":"PRESTATAIRE",
               "bloquante":true,"notifie":"CLIENT","message":"Le compte rendu de la prestation est disponible.",
               "champs":[
                 {"code":"dureeReelleMinutes","label":"Durée réelle","type":"DUREE","requis":true,"min":5,"max":600,"pas":5},
                 {"code":"observations","label":"Observations","type":"TEXT","requis":true,"lignes":3},
                 {"code":"produitsUtilises","label":"Produits utilisés","type":"TEXT","lignes":2}
               ]},
              {"code":"VALIDATION","etape":["validation","ATTENTE_PAIEMENT"],"titre":"Validation de la prestation",
               "description":"Confirmez que la prestation s'est bien passée.",
               "icone":"validation","couleur":"violet","acteur":"CLIENT",
               "bloquante":true,"notifie":"PRESTATAIRE","message":"Le client a rempli la validation de fin de prestation.",
               "champs":[
                 {"code":"conforme","label":"La prestation vous a-t-elle satisfait ?","type":"LIST","requis":true,
                  "valeurs":["Oui, pleinement","Oui, avec une remarque","Non"]},
                 {"code":"note","label":"Votre note","type":"NOTE"},
                 {"code":"commentaire","label":"Commentaire","type":"TEXT","lignes":3}
               ]}
            ]}
            """;

    /**
     * La configuration de départ à écrire pour ce service, ou null s'il n'y a rien à écrire :
     * service inconnu (aucune fiche), ou fiches déjà saisies (jamais écrasées).
     */
    public static String aCompleter(String typeService, String configurationActuelle) {
        if (configurationActuelle != null && !configurationActuelle.isBlank()) {
            return null;
        }
        switch (FichesConfig.cle(typeService)) {
            case "REPARATION":
                return REPARATION;
            case "SOINS":
                return SOINS;
            default:
                return null;
        }
    }
}