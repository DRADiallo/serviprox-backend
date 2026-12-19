package com.serviprox.serviprox_backend.service;

import com.serviprox.serviprox_backend.service.MissionConfig.Etape;
import com.serviprox.serviprox_backend.service.MissionConfig.TypeMission;

import java.util.List;

/**
 * ═══════════════════════════════════════════════════════════════════
 * COUCHE 1 — la progression d'une mission, étape par étape
 * ═══════════════════════════════════════════════════════════════════
 *
 * Les règles sont les MÊMES pour tous les services ; les étapes elles-mêmes
 * (leurs codes, leur ordre, leurs preuves exigées) viennent de la Couche 2
 * (MissionConfig). Cette classe ne connaît aucun nom de service ni de mission.
 *
 *   • on valide les étapes DANS L'ORDRE, une par une (pas de saut, pas de retour) ;
 *   • la mission doit d'abord être acceptée (CONFIRMEE) ;
 *   • valider deux fois la même étape (double toucher, réseau lent) n'est pas une
 *     erreur : le résultat est « déjà fait » et rien n'est modifié ;
 *   • une étape à preuve obligatoire n'est validée que si la preuve existe ;
 *   • la dernière étape termine la mission (TERMINEE), les autres la mettent EN_COURS.
 *
 * Classe sans Spring ni base : testable seule.
 */
public final class MissionProgression {

    private MissionProgression() {
    }

    // Statuts de l'affectation : ceux que AffectationService et l'ancien écran agent utilisent déjà
    public static final String EN_ATTENTE = "EN_ATTENTE";
    public static final String CONFIRMEE = "CONFIRMEE";
    public static final String EN_COURS = "EN_COURS";
    public static final String TERMINEE = "TERMINEE";
    public static final String REFUSEE = "REFUSEE";

    public enum Resultat { OK, DEJA_FAIT, REFUSE }

    /** Réponse à « peut-on valider cette étape maintenant ? » ; le message est prêt à afficher. */
    public record Verdict(Resultat resultat, String message) {
        public boolean autorise() {
            return resultat != Resultat.REFUSE;
        }
    }

    /** Position de la dernière étape validée (0 = première) ; −1 si aucune ou inconnue. */
    public static int indexDerniere(TypeMission type, String derniereValidee) {
        if (type == null || derniereValidee == null || derniereValidee.isBlank()) {
            return -1;
        }
        return type.indexDe(derniereValidee);
    }

    /** L'étape à valider ensuite ; null si la mission n'a pas d'étape ou si tout est validé. */
    public static Etape prochaine(TypeMission type, String derniereValidee) {
        if (type == null || type.etapes().isEmpty()) {
            return null;
        }
        int suivante = indexDerniere(type, derniereValidee) + 1;
        List<Etape> etapes = type.etapes();
        return suivante < etapes.size() ? etapes.get(suivante) : null;
    }

    /** Vrai si la dernière étape du type est validée. */
    public static boolean estTerminee(TypeMission type, String derniereValidee) {
        return type != null && !type.etapes().isEmpty()
                && indexDerniere(type, derniereValidee) == type.etapes().size() - 1;
    }

    /** Statut de l'affectation une fois cette étape validée. */
    public static String statutApres(TypeMission type, String codeValide) {
        if (type != null && !type.etapes().isEmpty()
                && type.indexDe(codeValide) == type.etapes().size() - 1) {
            return TERMINEE;
        }
        return EN_COURS;
    }

    /**
     * Peut-on valider `codeDemande` ?
     *
     * @param statut          statut actuel de l'affectation
     * @param type            le type de mission (configuré ou neutre)
     * @param derniereValidee code de la dernière étape validée (null si aucune)
     * @param codeDemande     l'étape que l'agent veut valider
     * @param preuvePresente  l'agent a-t-il déjà fourni la preuve de cette étape ?
     */
    public static Verdict valider(String statut, TypeMission type, String derniereValidee,
                                  String codeDemande, boolean preuvePresente) {
        if (codeDemande == null || codeDemande.isBlank()) {
            return refus("Étape manquante");
        }
        // Double toucher : la même étape est déjà validée → pas une erreur, rien à refaire
        if (derniereValidee != null && !derniereValidee.isBlank()
                && derniereValidee.trim().equalsIgnoreCase(codeDemande.trim())) {
            return new Verdict(Resultat.DEJA_FAIT, "Étape déjà validée");
        }
        String etat = (statut == null || statut.isBlank()) ? EN_ATTENTE : statut.trim().toUpperCase();
        switch (etat) {
            case CONFIRMEE:
            case EN_COURS:
                break;
            case EN_ATTENTE:
                return refus("Acceptez d'abord la mission");
            case REFUSEE:
                return refus("Cette mission a été refusée");
            case TERMINEE:
                return refus("Cette mission est déjà terminée");
            default:
                return refus("Statut de mission inattendu : " + etat);
        }
        if (type == null || type.etapes().isEmpty()) {
            return refus("Cette mission n'a aucune étape");
        }
        Etape attendue = prochaine(type, derniereValidee);
        if (attendue == null) {
            return refus("Toutes les étapes sont déjà validées");
        }
        if (!attendue.code().equalsIgnoreCase(codeDemande.trim())) {
            if (type.indexDe(codeDemande) < 0) {
                return refus("Étape inconnue : " + codeDemande.trim());
            }
            return refus("Validez d'abord l'étape « " + attendue.libelle() + " »");
        }
        if (attendue.preuveObligatoire() && !preuvePresente) {
            return refus("Une preuve photo est exigée pour cette étape");
        }
        return new Verdict(Resultat.OK, "OK");
    }

    private static Verdict refus(String message) {
        return new Verdict(Resultat.REFUSE, message);
    }
}