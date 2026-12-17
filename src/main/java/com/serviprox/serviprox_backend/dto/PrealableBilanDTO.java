package com.serviprox.serviprox_backend.dto;

import lombok.Data;

/**
 * Où en est la mission à terminer avant le bilan (ex. la collecte à domicile) pour une commande.
 * L'application n'en déduit rien : elle affiche « message » et grise le bilan tant que « bloque » est vrai.
 */
@Data
public class PrealableBilanDTO {
    /** Vrai si la configuration du service exige une mission avant le bilan pour cette commande. */
    private Boolean requis;
    /** Code et libellé de la mission exigée, tels que la configuration les donne. */
    private String code;
    private String libelle;
    /** AUCUNE, EN_ATTENTE, CONFIRMEE, EN_COURS, TERMINEE ou REFUSEE. */
    private String statut;
    private String nomAgent;
    /** Vrai tant que le bilan doit attendre. */
    private Boolean bloque;
    /** Phrase prête à afficher (en français). */
    private String message;

    // ── Agent qui n'a pas répondu ───────────────────────────────
    /** Téléphone de l'agent à qui la mission est confiée (pour que le prestataire l'appelle) ; null si aucun. */
    private String telephoneAgent;
    /** Minutes écoulées depuis l'envoi de la mission, tant que l'agent n'a pas répondu ; null sinon. */
    private Integer depuisMinutes;
    /** Attente (en minutes) avant de pouvoir confier la mission à un autre agent ; null si l'agent a répondu. */
    private Integer delaiMinutes;
    /** Vrai si l'agent n'a pas répondu et que l'attente est écoulée : le prestataire peut assigner un autre agent. */
    private Boolean reassignable;
}