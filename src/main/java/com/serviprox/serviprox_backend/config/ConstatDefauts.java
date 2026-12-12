package com.serviprox.serviprox_backend.config;

import java.util.Locale;
import java.util.Map;

/**
 * ═══════════════════════════════════════════════════════════════════
 * COUCHE 2 — valeurs d'amorçage de ConfigurationService.constatQuantite
 * ═══════════════════════════════════════════════════════════════════
 *
 * Ce sont des DONNÉES de configuration, pas de la logique : même rôle que les
 * JSON « etapes », « champsCommande » et « typesPrestation » de DataSeeder.
 * Elles décrivent ce qui change d'un service à l'autre dans le constat de quantité :
 *
 *   vocabulaire  les mots affichés (« Après pesée », « Après diagnostic »…)
 *   regles       justification obligatoire ? contenu déclaré à rapprocher des pièces ?
 *   unites       les unités proposées, leur nature (MESURE / COMPTAGE / FORFAIT),
 *                leurs décimales, le libellé du champ de saisie
 *
 * L'administrateur (back-office React, PUT /api/service-config/{id}/modifier) peut
 * les modifier à tout moment, et un nouveau service peut naître avec sa propre
 * configuration, sans toucher au code Java ni à Flutter. Un service sans configuration
 * retombe sur des règles NEUTRES (voir ConstatConfig côté serveur, ConstatConfig côté Flutter).
 *
 * Classe sans Spring : les valeurs sont testables seules.
 */
public final class ConstatDefauts {

    private ConstatDefauts() {
    }

    /** Pressing : la quantité se PÈSE (kg) ou se COMPTE (pièces) ; le contenu déclaré est contrôlé. */
    public static final String PRESSING = """
            {
              "actif": true,
              "vocabulaire": {
                "prefixeNote": "Après pesée",
                "aideSaisie": "Pesez ou comptez, puis saisissez la quantité constatée : le montant se recalcule.",
                "exempleMotif": "Ex : Après pesée, 5,2 kg au lieu de 4 kg annoncés",
                "rappelVerification": "À vérifier à la remise : quantités, état, pesée."
              },
              "regles": { "motifObligatoire": true, "controleContenuDeclare": true },
              "unites": [
                { "code": "kg", "libelle": "kg", "pluriel": "kg", "mode": "MESURE", "decimales": 2,
                  "libelleChamp": "POIDS CONSTATÉ APRÈS PESÉE" },
                { "code": "pièce", "libelle": "pièce", "pluriel": "pièces", "mode": "COMPTAGE",
                  "prefixeNote": "Après comptage" },
                { "code": "forfait", "libelle": "forfait", "pluriel": "forfaits", "mode": "FORFAIT" }
              ]
            }
            """;

    /** Réparation : on constate après DIAGNOSTIC un temps de travail (heures) ou des pièces ; pas de contenu déclaré. */
    public static final String REPARATION = """
            {
              "actif": true,
              "vocabulaire": {
                "prefixeNote": "Après diagnostic",
                "aideSaisie": "Après diagnostic, saisissez le temps de travail ou le nombre de pièces constatés : le montant se recalcule.",
                "exempleMotif": "Ex : Après diagnostic, 2 h de main-d'œuvre au lieu d'1 h annoncée",
                "rappelVerification": "À vérifier à la réception : appareil, accessoires, état."
              },
              "regles": { "motifObligatoire": true, "controleContenuDeclare": false },
              "unites": [
                { "code": "heure", "libelle": "heure", "pluriel": "heures", "mode": "MESURE", "decimales": 1,
                  "libelleChamp": "DURÉE CONSTATÉE" },
                { "code": "pièce", "libelle": "pièce", "pluriel": "pièces", "mode": "COMPTAGE",
                  "libelleChamp": "PIÈCES CONSTATÉES" },
                { "code": "forfait", "libelle": "forfait", "pluriel": "forfaits", "mode": "FORFAIT" }
              ]
            }
            """;

    /** Soins : on constate la DURÉE réellement effectuée ; pas de pesée, pas de contenu déclaré. */
    public static final String SOINS = """
            {
              "actif": true,
              "vocabulaire": {
                "prefixeNote": "Après la séance",
                "aideSaisie": "Saisissez la durée réellement effectuée : le montant se recalcule.",
                "exempleMotif": "Ex : Séance prolongée, 1,5 h au lieu d'1 h annoncée",
                "rappelVerification": "À vérifier avec le client : prestation réalisée et durée."
              },
              "regles": { "motifObligatoire": true, "controleContenuDeclare": false },
              "unites": [
                { "code": "heure", "libelle": "heure", "pluriel": "heures", "mode": "MESURE", "decimales": 2,
                  "libelleChamp": "DURÉE RÉELLE CONSTATÉE" },
                { "code": "séance", "libelle": "séance", "pluriel": "séances", "mode": "COMPTAGE" },
                { "code": "forfait", "libelle": "forfait", "pluriel": "forfaits", "mode": "FORFAIT" }
              ]
            }
            """;

    /** Table d'amorçage : code du service → sa configuration de départ. */
    private static final Map<String, String> PAR_SERVICE = Map.of(
            "pressing", PRESSING,
            "reparation", REPARATION,
            "soins", SOINS);

    /**
     * La configuration à écrire pour ce service, ou null s'il n'y a rien à écrire :
     *   • le service a déjà une configuration (modifiée ou non par l'admin) → on n'y touche JAMAIS ;
     *   • le service n'est pas l'un des trois services de base → il garde les règles neutres.
     */
    public static String aCompleter(String typeService, String configurationActuelle) {
        if (configurationActuelle != null && !configurationActuelle.isBlank()) {
            return null;
        }
        if (typeService == null) {
            return null;
        }
        return PAR_SERVICE.get(typeService.trim().toLowerCase(Locale.ROOT));
    }
}