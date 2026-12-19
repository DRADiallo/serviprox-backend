package com.serviprox.serviprox_backend.service;

import com.serviprox.serviprox_backend.service.MissionConfig.TypeMission;

import java.util.Locale;
import java.util.Optional;

/**
 * ════════════════════════════════════════════════════════════
 * COUCHE 1 — « une mission doit être terminée avant le bilan »
 * ════════════════════════════════════════════════════════════
 *
 * Exemple : pour une commande en « Collecte domicile », le prestataire confie d'abord la collecte à un
 * agent ; le bilan (la vérification qui fixe le prix) n'est possible qu'une fois la collecte terminée.
 *
 * Cette classe ne connaît AUCUN service (ni pressing, ni réparation, ni soins) :
 *   • quelle mission précède le bilan, et pour quels modes de dépôt, c'est la CONFIGURATION du service
 *     (ConfigurationService.missionsAgent : "avantBilan": true et "modesDepot": [...]) ;
 *   • ici, on lit seulement cette configuration et l'état de la mission.
 * Un service qui n'a pas ces deux réglages n'a aucun préalable : son bilan reste libre.
 *
 * Classe sans Spring ni base de données : testable seule.
 */
public final class PrealableBilan {

    /** Aucune mission de ce type n'a encore été confiée à un agent. */
    public static final String AUCUNE = "AUCUNE";

    /**
     * Ce que l'écran du prestataire doit savoir.
     * statut : AUCUNE, EN_ATTENTE, CONFIRMEE, EN_COURS, TERMINEE ou REFUSEE (null si rien n'est exigé).
     * bloque : vrai tant que le bilan doit attendre.
     */
    public record Etat(boolean requis, String code, String libelle, String statut,
                       String nomAgent, boolean bloque, String message) {
    }

    /** Aucun préalable : le bilan est libre. */
    public static final Etat LIBRE = new Etat(false, null, null, null, null, false, null);

    private PrealableBilan() {
    }

    /**
     * La mission à terminer avant le bilan pour ce mode de dépôt ; vide si la configuration n'en demande pas.
     * Le mode est comparé sans tenir compte des accents, des majuscules ni des séparateurs :
     * « Collecte domicile », « COLLECTE_DOMICILE » et « collecte-domicile » sont le même mode.
     */
    public static Optional<TypeMission> typeRequis(MissionConfig config, String modeDepot) {
        if (config == null) {
            return Optional.empty();
        }
        String mode = MissionConfig.normaliserCode(modeDepot);
        if (mode == null) {
            return Optional.empty();
        }
        for (TypeMission type : config.types()) {
            if (!type.avantBilan()) {
                continue;
            }
            for (String accepte : type.modesDepot()) {
                if (mode.equals(MissionConfig.normaliserCode(accepte))) {
                    return Optional.of(type);
                }
            }
        }
        return Optional.empty();
    }

    /**
     * L'état du préalable.
     *
     * @param requis         la mission exigée (résultat de typeRequis), ou null si rien n'est exigé
     * @param statutMission  statut de la mission confiée (null ou vide : aucune mission confiée)
     * @param nomAgent       nom de l'agent à qui elle est confiée (peut être vide)
     * @param commandeCreee  vrai tant que la commande attend son bilan (statut CREE) : ensuite plus rien ne bloque
     */
    public static Etat evaluer(TypeMission requis, String statutMission, String nomAgent, boolean commandeCreee) {
        if (requis == null) {
            return LIBRE;
        }
        String statut = (statutMission == null || statutMission.isBlank())
                ? AUCUNE : statutMission.trim().toUpperCase(Locale.ROOT);
        String agent = (nomAgent == null || nomAgent.isBlank()) ? "l'agent" : nomAgent.trim();
        String mission = "« " + requis.libelle() + " »";
        boolean terminee = MissionProgression.TERMINEE.equals(statut);

        String message = switch (statut) {
            case AUCUNE -> "Confiez la mission " + mission + " à un agent avant d'établir le bilan.";
            case MissionProgression.EN_ATTENTE ->
                    "En attente de la réponse de " + agent + " pour la mission " + mission + ".";
            case MissionProgression.CONFIRMEE ->
                    majuscule(agent) + " a accepté la mission " + mission + " et va se mettre en route.";
            case MissionProgression.EN_COURS ->
                    "La mission " + mission + " est en cours avec " + agent
                            + ". Le bilan sera possible une fois terminée.";
            case MissionProgression.TERMINEE ->
                    "La mission " + mission + " est terminée (" + agent + ") : vous pouvez établir le bilan.";
            case MissionProgression.REFUSEE ->
                    majuscule(agent) + " a refusé la mission " + mission + ". Confiez-la à un autre agent.";
            default -> "La mission " + mission + " n'est pas terminée.";
        };
        return new Etat(true, requis.code(), requis.libelle(), statut,
                nomAgent == null || nomAgent.isBlank() ? null : nomAgent.trim(),
                commandeCreee && !terminee, message);
    }

    private static String majuscule(String texte) {
        return texte.isEmpty() ? texte : texte.substring(0, 1).toUpperCase(Locale.ROOT) + texte.substring(1);
    }
}