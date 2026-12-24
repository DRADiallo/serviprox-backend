package com.serviprox.serviprox_backend.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * CodeReinitialisation — un code de « mot de passe oublié » envoyé par SMS.
 *
 * Une ligne par demande. Le code n'est JAMAIS enregistré en clair : seulement son empreinte BCrypt.
 * Le dernier code créé pour un compte est le seul valable ; les autres sont gardés une journée
 * pour compter les demandes de la dernière heure, puis effacés.
 *
 * La table est créée toute seule au démarrage (ddl-auto = update).
 */
@Entity
@Getter
@Setter
@Table(name = "codes_reinitialisation")
public class CodeReinitialisation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // Le compte (acteur) qui a demandé le code
    @Column(nullable = false)
    private Long acteurId;

    // Empreinte BCrypt du code à 6 chiffres
    @Column(nullable = false)
    private String codeHache;

    @Column(nullable = false)
    private LocalDateTime creeLe;

    // Après cette heure, le code est refusé
    @Column(nullable = false)
    private LocalDateTime expireAt;

    // Nombre d'essais faux déjà faits avec ce code
    @Column(nullable = false)
    private int tentatives;
}