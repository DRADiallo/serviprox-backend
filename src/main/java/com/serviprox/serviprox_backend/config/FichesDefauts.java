package com.serviprox.serviprox_backend.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.serviprox.serviprox_backend.service.FichesConfig;

import java.util.List;
import java.util.Map;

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
 *   réparation  CREE → CONFIRMEE → diagnostic → reparation → ATTENTE_PAIEMENT → livraison → CLOTUREE
 *               (« livraison » : le retour de l'appareil, au choix du client ; voir EtapesDefauts)
 *   soins       CREE → CONFIRMEE → reservation → intervention → validation → ATTENTE_PAIEMENT → CLOTUREE
 *
 * Réparation (24/12) : le DIAGNOSTIC se fait dès que l'appareil est entre les mains du réparateur, que le client l'ait
 * déposé lui-même ou qu'un agent l'ait collecté, donc AVANT le devis : la fiche est attachée à l'étape « CREE », et
 * le bouton du réparateur (CREE → CONFIRMEE) ouvre d'abord le diagnostic, puis le devis. Le prix n'est donc plus fixé
 * avant d'avoir regardé l'appareil. Une fiche de l'acteur PRESTATAIRE attachée à « CREE » n'est jamais proposée au
 * client à la commande (seules les fiches du CLIENT le sont).
 * Une fiche peut citer plusieurs noms d'étape (« etape »: ["reparation","EN_REPARATION"]) : le
 * prestataire choisit librement le nom de ses étapes, la fiche s'accroche au premier nom que la commande
 * possède.
 *
 * Retour de l'appareil (24/12) : la RÉCEPTION s'attache à l'étape « livraison » quand la commande en a une (le client
 * vérifie l'appareil qu'on lui rapporte) ; sans cette étape (anciennes commandes), elle reste attachée au paiement.
 */
public final class FichesDefauts {

    private FichesDefauts() {
    }

    /** Réparation : le Diagnostic se fait dès la réception de l'appareil, avant le devis (version du 24/12). */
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
              {"code":"RECEPTION","etape":["livraison","EN_LIVRAISON","restitution","ATTENTE_PAIEMENT"],
               "titre":"Réception de l'appareil",
               "description":"Vérifiez l'appareil qui vous est rendu.",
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

    /** Version du 24/12 (lot précédent) : la réception de l'appareil était attachée à « restitution » / « ATTENTE_PAIEMENT », avant le paiement. */
    private static final String REPARATION_V2 = """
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

    /** Version de départ livrée jusqu'au 24/12 : le diagnostic arrivait APRÈS le devis (étape « diagnostic »). */
    private static final String REPARATION_V1 = """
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

    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** Versions de départ DÉJÀ livrées, remplacées par la version actuelle tant que personne ne les a modifiées. */
    private static final Map<String, List<String>> ANCIENNES_VERSIONS = Map.of(
            "REPARATION", List.of(REPARATION_V1, REPARATION_V2));

    /**
     * La configuration de départ à écrire pour ce service, ou null s'il n'y a rien à écrire :
     *   • le service n'a aucune fiche → on écrit celle de départ ;
     *   • le service a une ancienne version de départ, jamais modifiée (même contenu, mise en page ou ordre des clés
     *     ignorés) → on la remplace par la version actuelle ;
     *   • toute autre valeur (fiches saisies ou modifiées par l'administrateur) → on n'y touche JAMAIS ;
     *   • service inconnu → aucune fiche (le pressing n'en a pas).
     */
    public static String aCompleter(String typeService, String configurationActuelle) {
        String cle = FichesConfig.cle(typeService);
        String actuelle;
        switch (cle) {
            case "REPARATION":
                actuelle = REPARATION;
                break;
            case "SOINS":
                actuelle = SOINS;
                break;
            default:
                return null;
        }
        if (configurationActuelle == null || configurationActuelle.isBlank()) {
            return actuelle;
        }
        for (String ancienne : ANCIENNES_VERSIONS.getOrDefault(cle, List.of())) {
            if (memeContenu(ancienne, configurationActuelle)) {
                return actuelle;
            }
        }
        return null;
    }

    /** Deux textes JSON qui disent la même chose (mise en page et ordre des clés ignorés) ; faux si l'un est illisible. */
    private static boolean memeContenu(String a, String b) {
        try {
            return MAPPER.readTree(a).equals(MAPPER.readTree(b));
        } catch (Exception e) {
            return false;
        }
    }
}