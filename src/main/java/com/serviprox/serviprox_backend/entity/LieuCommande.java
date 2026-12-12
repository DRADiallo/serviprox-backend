package com.serviprox.serviprox_backend.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * ═══════════════════════════════════════════════════════════════════
 * COUCHE 1 — le lieu où le client est servi pour une commande
 * ═══════════════════════════════════════════════════════════════════
 *
 * Collecte à domicile (pressing), intervention sur site (réparation), soin à
 * domicile : c'est toujours la même chose, un LIEU chez le client. Aucun mot
 * métier ici. Ce que l'agent y fait (collecter, réparer, soigner) est décrit en
 * Couche 2 (ConfigurationService.missionsAgent).
 *
 * Une table à part, liée à la commande par son numéro : la commande elle-même
 * n'est pas modifiée.
 *
 *   adresse     texte libre saisi par le client (« Médina, rue 10 x 11 »)
 *   latitude / longitude   épingle posée sur la carte (les deux ou aucune)
 *   repere      indication d'accès (« près de la pharmacie, 2e étage »)
 *   origine     qui a renseigné le lieu : CLIENT, PRESTATAIRE, AGENT ou ADMIN
 */
@Entity
@Data
@Table(name = "lieux_commande")
@NoArgsConstructor
public class LieuCommande {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private Long commandeId;

    @Column(length = 300)
    private String adresse;

    @Column
    private Double latitude;

    @Column
    private Double longitude;

    @Column(length = 300)
    private String repere;

    @Column(length = 20)
    private String origine;

    @Column
    private LocalDateTime dateMiseAJour = LocalDateTime.now();
}