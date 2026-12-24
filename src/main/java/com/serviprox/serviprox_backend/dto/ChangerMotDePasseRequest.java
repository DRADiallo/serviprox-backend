package com.serviprox.serviprox_backend.dto;

import lombok.Getter;
import lombok.Setter;

/**
 * Ce que l'application envoie pour changer son mot de passe.
 *
 * Pas de @Data ici : sa méthode toString() écrirait les mots de passe dans les journaux.
 */
@Getter
@Setter
public class ChangerMotDePasseRequest {
    private String ancienMotDePasse;
    private String nouveauMotDePasse;
}