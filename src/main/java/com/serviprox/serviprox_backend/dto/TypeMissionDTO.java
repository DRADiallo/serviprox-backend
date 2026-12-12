package com.serviprox.serviprox_backend.dto;

import lombok.Data;

/**
 * Un type de mission proposé au prestataire pour une commande (Couche 2 du service de la commande).
 * Sert à choisir « quelle mission confier à l'agent » sans que l'application connaisse les services.
 */
@Data
public class TypeMissionDTO {
    private String code;
    private String libelle;
    private String icone;
    private String couleur;
    /** Étape de commande à laquelle cette mission correspond d'habitude (information). */
    private String etapeCommande;
    private Integer nombreEtapes;
    /** Vrai si une affectation de ce type existe déjà pour la commande (et n'a pas été refusée). */
    private Boolean dejaAssignee;
    /** Statut de cette affectation, si elle existe. */
    private String statutAffectation;
    private String nomAgent;
}