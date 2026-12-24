package com.serviprox.serviprox_backend.dto;

import lombok.Getter;
import lombok.Setter;

/**
 * Corps des deux appels « mot de passe oublié » :
 *   1. POST /api/auth/mot-de-passe-oublie          → email + telephone
 *   2. POST /api/auth/reinitialiser-mot-de-passe   → email + telephone + code + nouveauMotDePasse
 *
 * @Getter @Setter et NON @Data : @Data écrirait le mot de passe dans toString() (donc dans les journaux).
 */
@Getter
@Setter
public class ReinitialisationRequest {
    private String email;
    private String telephone;
    private String code;
    private String nouveauMotDePasse;
}