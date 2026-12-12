package com.serviprox.serviprox_backend.entity;


import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Entity
@Data
@Table(name = "affectations")
@NoArgsConstructor
@AllArgsConstructor
public class Affectation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column
    private LocalDateTime dateAffectation = LocalDateTime.now();

    @Column
    private String statut = "EN_ATTENTE";

    @Column
    private Integer ordrePassage;

    @Column
    private String zoneGeographique;

    // : type d'affectation
    // COLLECTE → agent va chercher chez client
    // LIVRAISON → agent livre chez client
    @Column
    private String typeAffectation;


    // ── Module « mission » : où en est l'agent ──
    @Column
    private String etapeMission;          // code de la dernière étape validée

    @Column(columnDefinition = "TEXT")
    private String journalMission;        // heure de chaque étape validée (JSON)

    @ManyToOne
    @JoinColumn(name = "agentLivreur_id")
    private Agent agent;

    @ManyToOne
    @JoinColumn(name = "commande_id")
    private Commande commande;
}
