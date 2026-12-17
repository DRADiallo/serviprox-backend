package com.serviprox.serviprox_backend.service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Locale;

/**
 * COUCHE 1 — la règle « l'agent n'a pas répondu à la mission qu'on lui a confiée ».
 *
 * Quand le prestataire confie une mission à un agent, l'agent doit l'accepter ou la refuser.
 * S'il tarde, le prestataire a deux moyens : l'appeler, ou la confier à un autre agent disponible.
 * Cette classe dit seulement SI et QUAND le second moyen est permis ; elle ne connaît ni la base
 * de données ni Spring (elle se teste donc seule).
 *
 *   • tant que l'agent n'a pas répondu (statut EN_ATTENTE), la mission peut lui être retirée une fois
 *     le délai d'attente écoulé (5 minutes par défaut, réglable : serviprox.mission.delai-reponse-min) ;
 *   • une mission acceptée, commencée, terminée ou refusée n'est jamais retirée par cette règle
 *     (une mission refusée se remplace déjà sans attente, ailleurs dans le module).
 *
 * Aucun service n'est cité ici : la règle est la même pour le pressing, la réparation, les soins
 * et les services à venir.
 */
public final class DelaiReponse {

    /** « Quelques minutes » : l'attente avant de pouvoir confier la mission à un autre agent. */
    public static final int DELAI_PAR_DEFAUT = 5;

    /** Borne haute raisonnable (24 h) : une valeur plus grande ou négative est ramenée au défaut. */
    public static final int DELAI_MAX = 24 * 60;

    private DelaiReponse() {
    }

    /**
     * enAttente        : l'agent n'a pas encore répondu ;
     * minutesEcoulees  : minutes écoulées depuis l'envoi de la mission (−1 si la date est inconnue) ;
     * minutesRestantes : minutes à attendre encore avant de pouvoir la retirer (0 si c'est déjà permis) ;
     * retirable        : la mission peut être retirée à son agent, pour être confiée à un autre.
     */
    public record Verdict(boolean enAttente, long minutesEcoulees, long minutesRestantes, boolean retirable) {
        /** L'agent a déjà répondu (ou la mission est finie) : cette règle ne s'applique pas. */
        public static final Verdict AUCUN = new Verdict(false, 0, 0, false);
    }

    /** Le délai à appliquer : 0 (aucune attente) à 1 440 minutes ; toute autre valeur redonne le défaut. */
    public static int delaiValide(int brut) {
        return (brut < 0 || brut > DELAI_MAX) ? DELAI_PAR_DEFAUT : brut;
    }

    public static Verdict evaluer(String statut, LocalDateTime dateAffectation, LocalDateTime maintenant,
                                  int delaiMinutes) {
        if (!estEnAttente(statut)) {
            return Verdict.AUCUN;
        }
        long delaiSecondes = delaiValide(delaiMinutes) * 60L;
        if (dateAffectation == null || maintenant == null) {
            // Ancienne ligne sans date : impossible de prouver que la mission est récente.
            return new Verdict(true, -1, 0, true);
        }
        long ecoulees = Math.max(0, Duration.between(dateAffectation, maintenant).getSeconds());
        boolean retirable = ecoulees >= delaiSecondes;
        long restantes = retirable ? 0 : (delaiSecondes - ecoulees + 59) / 60;
        return new Verdict(true, ecoulees / 60, restantes, retirable);
    }

    /** Une affectation sans statut vaut « en attente » (comme partout dans le module des missions). */
    public static boolean estEnAttente(String statut) {
        return statut == null || statut.isBlank()
                || "EN_ATTENTE".equals(statut.trim().toUpperCase(Locale.ROOT));
    }

    // ── Les phrases montrées au prestataire ─────────────────────────────────

    /** Refus tant que le délai n'est pas écoulé. */
    public static String messageTropTot(String nomAgent, Verdict verdict) {
        String qui = estVide(nomAgent) ? "L'agent" : nomAgent.trim();
        String depuis = verdict.minutesEcoulees() <= 0
                ? "à l'instant" : "il y a " + verdict.minutesEcoulees() + " min";
        return qui + " a été prévenu " + depuis + " : attendez encore " + verdict.minutesRestantes()
                + " min avant de confier la mission à un autre agent, ou appelez-le.";
    }

    /** Refus quand on choisit de nouveau l'agent qui n'a pas répondu. */
    public static String messageMemeAgent(String nomAgent) {
        String qui = estVide(nomAgent) ? "Cet agent" : nomAgent.trim();
        return qui + " a déjà cette mission et n'a pas encore répondu : choisissez un autre agent, ou appelez-le.";
    }

    /** « PRISE_EN_CHARGE » → « Prise en charge » (pour les messages où la configuration n'est pas sous la main). */
    public static String libelleDepuisCode(String code) {
        if (estVide(code)) {
            return "Mission";
        }
        String texte = code.trim().replace('_', ' ').replace('-', ' ').toLowerCase(Locale.ROOT);
        return Character.toUpperCase(texte.charAt(0)) + texte.substring(1);
    }

    private static boolean estVide(String s) {
        return s == null || s.isBlank();
    }
}