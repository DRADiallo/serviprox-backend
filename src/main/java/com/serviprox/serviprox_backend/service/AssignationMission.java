package com.serviprox.serviprox_backend.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Locale;

/**
 * ════════════════════════════════════════════════════════════
 * COUCHE 1 — « peut-on encore confier cette mission à un agent ? »
 * ════════════════════════════════════════════════════════════
 *
 * Deux règles, les mêmes pour TOUS les services :
 *
 *   1. une commande clôturée ou annulée n'accepte plus aucune mission
 *      (par exemple : plus de livraison à confier quand le client est venu chercher sa commande) ;
 *
 *   2. une mission est rattachée à une étape de la commande ; quand la commande a DÉJÀ dépassé cette étape,
 *      la mission n'a plus de sens (par exemple : plus de collecte à confier quand la commande est déjà
 *      en traitement). Tant que la commande n'a pas atteint l'étape, ou qu'elle y est, c'est permis.
 *
 * Cette classe ne connaît AUCUN service (ni pressing, ni réparation, ni soins) :
 *   • à quelle étape une mission est rattachée, c'est la CONFIGURATION du service
 *     (ConfigurationService.missionsAgent → « etapeCommande » de chaque type de mission) ;
 *   • l'ordre des étapes, c'est le SNAPSHOT de la commande (Commande.etapesEffectives) ;
 *   • où en est la commande, c'est son statut et son étape courante.
 * Ajouter un service = écrire sa configuration, pas une ligne ici.
 *
 * Elle ne bloque jamais « dans le doute » : si le type de mission n'a pas d'étape, si l'étape n'est pas dans
 * la liste de la commande, ou si la liste est illisible, seule la règle 1 s'applique.
 *
 * Classe sans Spring ni base de données : testable seule.
 */
public final class AssignationMission {

    public static final String EN_COURS = "EN_COURS";
    public static final String CLOTUREE = "CLOTUREE";
    public static final String ANNULEE = "ANNULEE";

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private AssignationMission() {
    }

    /** Le verdict, avec la raison quand c'est non. */
    public record Decision(boolean autorisee, String motif) {

        public static Decision oui() {
            return new Decision(true, null);
        }

        public static Decision non(String motif) {
            return new Decision(false, motif);
        }

        /** Pour la ligne sous le type de mission dans la fenêtre du prestataire ; null si c'est permis. */
        public String pourLaTuile() {
            return autorisee ? null : "Plus possible : " + motif + ".";
        }

        /** Pour le message d'erreur quand on essaie quand même ; null si c'est permis. */
        public String pourLeRefus(String libelleMission) {
            if (autorisee) {
                return null;
            }
            String nom = (libelleMission == null || libelleMission.isBlank())
                    ? "Cette mission" : "« " + libelleMission.trim() + " »";
            return nom + " n'est plus possible : " + motif + ".";
        }
    }

    // ═══════════════════════════════════════════════════════════
    // La règle
    // ═══════════════════════════════════════════════════════════

    /**
     * @param statutCommande       le statut universel de la commande (CREE, CONFIRMEE, EN_COURS, …)
     * @param etapeCourante        l'étape métier en cours (ex. « traitement ») ; peut être null
     * @param etapesEffectivesJson les étapes de la commande, en JSON (["CREE","CONFIRMEE","collecte",…]) ; peut être null
     * @param etapeDuType          l'étape de la commande à laquelle la mission est rattachée (configuration) ; peut être vide
     */
    public static Decision verifier(String statutCommande, String etapeCourante,
                                    String etapesEffectivesJson, String etapeDuType) {
        return verifier(statutCommande, etapeCourante, lireEtapes(etapesEffectivesJson), etapeDuType);
    }

    public static Decision verifier(String statutCommande, String etapeCourante,
                                    List<String> etapes, String etapeDuType) {
        String statut = normaliser(statutCommande);
        // Règle 1 : une commande terminée n'accepte plus de mission
        if (CLOTUREE.equals(statut)) {
            return Decision.non("la commande est déjà clôturée");
        }
        if (ANNULEE.equals(statut)) {
            return Decision.non("la commande est annulée");
        }
        // Règle 2 : l'étape de la mission est-elle déjà dépassée ?
        // indexDe vaut -1 sans liste, sans étape pour la mission, ou si l'étape n'est pas dans la liste : on ne bloque pas.
        int visee = indexDe(etapes, etapeDuType);
        int actuelle = indexDe(etapes, position(statut, etapeCourante, etapes));
        if (visee >= 0 && actuelle > visee) {
            return Decision.non("la commande est déjà passée à l'étape « " + nomEtape(etapes.get(actuelle)) + " »");
        }
        return Decision.oui();
    }

    /**
     * Où en est la commande dans sa liste d'étapes ? Même convention que CommandeService.avancer :
     * pendant EN_COURS, c'est l'étape courante ; sinon c'est le statut (ATTENTE_PAIEMENT, CONFIRMEE…).
     * Un statut absent de la liste (ex. LITIGE) retombe sur la dernière étape connue.
     */
    static String position(String statut, String etapeCourante, List<String> etapes) {
        boolean aUneEtape = !vide(etapeCourante);
        if (EN_COURS.equals(statut) && aUneEtape) {
            return etapeCourante.trim();
        }
        if (indexDe(etapes, statut) >= 0) {
            return statut;
        }
        return aUneEtape ? etapeCourante.trim() : null;
    }

    /** Les étapes d'une commande ; null si le texte est vide ou illisible (on ne bloque alors rien sur l'étape). */
    static List<String> lireEtapes(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return MAPPER.readValue(json, new TypeReference<List<String>>() {
            });
        } catch (Exception e) {
            return null;
        }
    }

    // ═══════════════════════════════════════════════════════════
    // Petits outils
    // ═══════════════════════════════════════════════════════════

    private static int indexDe(List<String> etapes, String nom) {
        if (etapes == null || vide(nom)) {
            return -1;
        }
        String cherche = nom.trim();
        for (int i = 0; i < etapes.size(); i++) {
            String e = etapes.get(i);
            if (e != null && e.trim().equalsIgnoreCase(cherche)) {
                return i;
            }
        }
        return -1;
    }

    /** Le nom d'une étape tel qu'on le lit dans une phrase : les statuts universels en français courant. */
    private static String nomEtape(String etape) {
        String e = etape == null ? "" : etape.trim();
        switch (e.toUpperCase(Locale.ROOT)) {
            case "CREE":
                return "commande créée";
            case "CONFIRMEE":
                return "commande confirmée";
            case "ATTENTE_PAIEMENT":
                return "attente de paiement";
            case "LITIGE":
                return "litige";
            default:
                return e;
        }
    }

    private static String normaliser(String statut) {
        return statut == null ? "" : statut.trim().toUpperCase(Locale.ROOT);
    }

    private static boolean vide(String s) {
        return s == null || s.isBlank();
    }
}