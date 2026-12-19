package com.serviprox.serviprox_backend.dto;

import lombok.Data;

/**
 * Où en est la livraison à domicile d'une commande, vue par celui qui la regarde (client ou prestataire).
 * L'application n'en déduit rien : elle affiche « message » et active les boutons selon les indicateurs.
 */
@Data
public class LivraisonClientDTO {

    /** Vrai si la livraison à domicile existe pour cette commande (le service la propose, une étape suit le paiement). */
    private Boolean possible;

    /** Le choix du client : true = livraison à domicile, false = il récupère lui-même, null = pas encore choisi. */
    private Boolean livraisonDemandee;

    /** Vrai tant que le client doit choisir avant de pouvoir payer en ligne. */
    private Boolean choixRequis;

    /** Vrai si le client peut encore faire ou changer son choix (commande au paiement, aucun paiement enregistré). */
    private Boolean peutChoisir;

    // ── Les phrases de la configuration du service (Couche 2) ─────────
    private String question;
    private String reponseOui;
    private String reponseNon;

    /** Code de la mission de livraison (ex. LIVRAISON) et étape de la commande qui suit le paiement. */
    private String codeMission;
    private String etapeLivraison;

    // ── La livraison une fois la commande payée ───────────────────────
    /** Vrai si la commande est payée et en cours de livraison (le client attend sa commande). */
    private Boolean enLivraison;

    /** AUCUNE, EN_ATTENTE, CONFIRMEE, EN_COURS, TERMINEE ou REFUSEE. */
    private String statutMission;
    private String nomAgent;

    /**
     * Vrai quand l'agent a terminé et que le client n'a pas encore confirmé : il peut confirmer la réception ou
     * signaler un problème.
     */
    private Boolean peutConfirmer;

    /** Vrai quand le client a confirmé avoir reçu et vérifié sa commande (la commande attend la clôture du prestataire). */
    private Boolean receptionConfirmee;

    /**
     * Vrai si le prestataire (ou l'administrateur) peut clôturer la commande maintenant : elle est payée, en
     * livraison, et le client a confirmé la réception. Toujours faux pour le client.
     */
    private Boolean peutCloturer;

    /** Phrase prête à afficher (en français), adaptée à celui qui la lit ; null s'il n'y a rien à dire. */
    private String message;
}