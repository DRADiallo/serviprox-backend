package com.serviprox.serviprox_backend.dto;

import lombok.Getter;
import lombok.Setter;

/**
 * Ce que l'application envoie pour modifier ses coordonnées.
 *
 * Un champ absent ou vide n'est pas modifié.
 * motDePasse : le mot de passe actuel, demandé seulement quand le numéro de téléphone change
 * (le numéro sert à se connecter).
 *
 * Pas de @Data ici : sa méthode toString() écrirait le mot de passe dans les journaux.
 */
@Getter
@Setter
public class ModifierCompteRequest {
    private String prenom;
    private String nom;
    private String telephone;
    private String motDePasse;
}