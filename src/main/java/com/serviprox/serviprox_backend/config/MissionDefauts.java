package com.serviprox.serviprox_backend.config;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * ═══════════════════════════════════════════════════════════════════
 * COUCHE 2 — valeurs d'amorçage de ConfigurationService.missionsAgent
 * ═══════════════════════════════════════════════════════════════════
 *
 * Ce sont des DONNÉES de configuration, pas de la logique : même rôle que les JSON
 * « etapes », « champsCommande » et « constatQuantite » de DataSeeder / ConstatDefauts.
 * Elles décrivent ce qui change d'un service à l'autre dans le travail de terrain :
 *
 *   pressing   : Collecte (client → atelier) et Livraison (atelier → client)
 *   réparation : Prise en charge, Intervention sur site, Restitution
 *   soins      : Intervention à domicile, avec mesure de la durée de la prestation
 *
 * L'administrateur peut les modifier (back-office React) et un nouveau service peut
 * naître avec ses propres missions, sans toucher au code Java ni à Flutter.
 * Le format est expliqué dans MissionConfig.
 *
 * Classe sans Spring : les valeurs sont testables seules.
 */
public final class MissionDefauts {

    private MissionDefauts() {
    }

    /**
     * Pressing : l'agent collecte chez le client puis remet à l'atelier ; l'inverse à la livraison.
     * La livraison est AU CHOIX DU CLIENT ("optionClient") : il choisit avant de payer, puis confirme la réception
     * (voir LivraisonClient). Les phrases de la question viennent d'ici, pas du code.
     */
    public static final String PRESSING = """
            {
              "missions": [
                {
                  "code": "COLLECTE",
                  "libelle": "Collecte chez le client",
                  "icone": "domicile",
                  "couleur": "vert",
                  "etapeCommande": "collecte",
                  "avantBilan": true,
                  "modesDepot": ["Collecte domicile", "Collecte à domicile"],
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
                  "optionClient": true,
                  "questionClient": "Souhaitez-vous être livré à domicile ?",
                  "reponseOui": "Oui, livrez-moi",
                  "reponseNon": "Non, je viendrai récupérer ma commande",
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
                      "notifie": "CLIENT",
                      "message": "Votre commande vous a été remise. Vérifiez-la, puis confirmez la réception dans l'application." }
                  ]
                }
              ]
            }
            """;


    /** Version du 17/12 : la collecte avant le bilan, mais pas encore le choix de la livraison par le client (voir ANCIENNES_VERSIONS). */
    private static final String PRESSING_V1 = """
            {
              "missions": [
                {
                  "code": "COLLECTE",
                  "libelle": "Collecte chez le client",
                  "icone": "domicile",
                  "couleur": "vert",
                  "etapeCommande": "collecte",
                  "avantBilan": true,
                  "modesDepot": ["Collecte domicile", "Collecte à domicile"],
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

    /** Version du 12/12, la toute première (ni la collecte avant le bilan, ni le choix de la livraison) : voir ANCIENNES_VERSIONS. */
    private static final String PRESSING_V0 = """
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

    /** Version du 12/12 de la réparation (sans la prise en charge avant le bilan) : voir ANCIENNES_VERSIONS. */
    private static final String REPARATION_V0 = """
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

    /**
     * Réparation : prise en charge de l'équipement, intervention sur site, restitution.
     *
     * « modesLibres » (24/12) : les modes de dépôt qui ne demandent AUCUN agent. Le client d'une réparation peut
     * toujours apporter lui-même son appareil : ce mode est ajouté à la liste du prestataire (voir ModesDepot),
     * même s'il n'a coché que « Collecte à domicile ». Aucune mission n'est alors exigée avant le devis.
     *
     * Retour de l'appareil (24/12) : comme la livraison du pressing, la RESTITUTION est AU CHOIX DU CLIENT
     * (« optionClient »). Elle est rattachée à l'étape « livraison », qui suit le paiement (voir EtapesDefauts) :
     * le client choisit avant de payer « on me rapporte l'appareil » ou « je viens le chercher à l'atelier », puis
     * confirme la réception (voir LivraisonClient). Rien de cela n'est écrit dans le code : ce sont ces données.
     */
    public static final String REPARATION = """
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
                  "etapeCommande": "livraison",
                  "optionClient": true,
                  "questionClient": "Souhaitez-vous qu'on vous rapporte l'appareil à domicile ?",
                  "reponseOui": "Oui, rapportez-moi l'appareil",
                  "reponseNon": "Non, je viendrai le récupérer à l'atelier",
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
                      "notifie": "CLIENT",
                      "message": "Votre appareil vous a été restitué. Vérifiez-le, puis confirmez la réception dans l'application." }
                  ]
                }
              ]
            }
            """;

    /** Version du 24/12 (lot précédent) de la réparation : la restitution n'était pas encore au choix du client : voir ANCIENNES_VERSIONS. */
    private static final String REPARATION_V2 = """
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

    /** Version d'avant le 24/12 de la réparation (sans les modes libres) : voir ANCIENNES_VERSIONS. */
    private static final String REPARATION_V1 = """
            {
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

    /** Soins : l'intervenant se rend chez le client ; la durée de la prestation est mesurée. */
    public static final String SOINS = """
            {
              "missions": [
                {
                  "code": "INTERVENTION_DOMICILE",
                  "libelle": "Intervention à domicile",
                  "icone": "soin",
                  "couleur": "violet",
                  "etapeCommande": "intervention",
                  "consignes": "Présentez-vous, confirmez la prestation avec le client, puis démarrez la prestation.",
                  "etapes": [
                    { "code": "EN_ROUTE", "libelle": "Je pars chez le client", "cible": "CLIENT",
                      "notifie": "CLIENT", "message": "Votre intervenant est en route." },
                    { "code": "SUR_PLACE", "libelle": "Je suis arrivé chez le client", "cible": "CLIENT",
                      "arrivee": true, "notifie": "CLIENT", "message": "Votre intervenant est arrivé." },
                    { "code": "PRESTATION", "libelle": "Début de la prestation", "cible": "CLIENT",
                      "chrono": true },
                    { "code": "PRESTATION_TERMINEE", "libelle": "Prestation terminée", "cible": "CLIENT",
                      "notifie": "PRESTATAIRE", "message": "La prestation à domicile est terminée." }
                  ]
                }
              ]
            }
            """;

    /** Clés = ConfigurationService.typeService en minuscules (comme dans DataSeeder). */
    private static final Map<String, String> PAR_SERVICE = Map.of(
            "pressing", PRESSING,
            "reparation", REPARATION,
            "soins", SOINS);

    /**
     * Versions de départ DÉJÀ livrées, remplacées par la version actuelle tant que personne ne les a modifiées.
     * (Une configuration modifiée par l'administrateur ne correspond à aucune d'elles : elle n'est jamais touchée.)
     *
     * Pourquoi la toute première version (12/12) y figure aussi : une base qui l'a gardée n'a NI la règle
     * « la collecte avant le bilan » NI le choix de la livraison par le client, et rien ne le dit : le prestataire
     * peut alors faire avancer une commande en collecte à domicile sans que l'agent ait collecté.
     */
    private static final Map<String, List<String>> ANCIENNES_VERSIONS = Map.of(
            "pressing", List.of(PRESSING_V0, PRESSING_V1),
            "reparation", List.of(REPARATION_V0, REPARATION_V1, REPARATION_V2));

    private static final ObjectMapper MAPPER = new ObjectMapper();

    /**
     * La configuration à écrire pour ce service, ou null s'il n'y a rien à écrire :
     *   • le service n'a pas de configuration → on écrit celle de départ ;
     *   • le service a une ancienne version de départ, jamais modifiée (même contenu, mise en page ou ordre
     *     des clés ignorés) → on la remplace par la version actuelle ;
     *   • toute autre configuration (modifiée par l'admin) → on n'y touche JAMAIS ;
     *   • le service n'est pas l'un des trois services de base → il n'a pas de mission configurée
     *     (les missions neutres s'appliquent).
     */
    public static String aCompleter(String typeService, String configurationActuelle) {
        if (typeService == null) {
            return null;
        }
        String cle = typeService.trim().toLowerCase(Locale.ROOT);
        String actuelle = PAR_SERVICE.get(cle);
        if (actuelle == null) {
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

    /**
     * Vrai si la configuration de départ de ce service exige une mission avant le bilan (pressing : la collecte ;
     * réparation : la prise en charge). Sert au journal de démarrage : une règle attendue mais absente est signalée.
     * Lit la configuration de départ, ne teste jamais le nom d'un service : un nouveau service sans règle de départ
     * n'est pas concerné.
     */
    public static boolean regleAvantBilanAttendue(String typeService) {
        if (typeService == null) {
            return false;
        }
        String depart = PAR_SERVICE.get(typeService.trim().toLowerCase(Locale.ROOT));
        if (depart == null) {
            return false;
        }
        try {
            for (JsonNode mission : MAPPER.readTree(depart).path("missions")) {
                if (mission.path("avantBilan").asBoolean(false)) {
                    return true;
                }
            }
        } catch (Exception e) {
            return false;
        }
        return false;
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