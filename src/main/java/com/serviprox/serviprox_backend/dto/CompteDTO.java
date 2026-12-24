package com.serviprox.serviprox_backend.dto;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * DTO Compte — ce que l'application affiche dans « Mon profil » :
 * l'identité de l'utilisateur connecté (jamais le mot de passe).
 * Le même DTO sert pour tous les rôles.
 */
@Data
public class CompteDTO {
    private Long id;
    private String prenom;
    private String nom;
    private String email;
    private String telephone;
    private String role;
    private String statut;
    private LocalDateTime dateCreation;
}