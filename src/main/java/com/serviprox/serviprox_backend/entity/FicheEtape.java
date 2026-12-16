package com.serviprox.serviprox_backend.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * ═══════════════════════════════════════════════════════════════════
 * COUCHE 1 — la saisie d'une fiche d'étape pour une commande
 * ═══════════════════════════════════════════════════════════════════
 *
 * « Diagnostic » d'une réparation, « Compte rendu » d'un soin, « Réception de l'appareil »… :
 * pour le noyau c'est toujours la même chose — quelqu'un remplit, à une étape de la commande,
 * un petit formulaire. Aucun mot métier dans cette classe.
 *
 * Comme dans openEHR, la DONNÉE (donnees) est séparée de sa DÉFINITION :
 *   - donnees     ce qui a été saisi, en JSON {"champ": valeur} ;
 *   - definition  la fiche telle qu'elle était configurée au moment de la saisie (Couche 2, copie
 *                 figée). Une fiche enregistrée reste donc lisible telle quelle, même si
 *                 l'administrateur change ensuite la configuration du service.
 *
 * Une seule ligne par fiche et par commande (code unique) : modifier une fiche met cette ligne à jour.
 * La table est créée automatiquement au démarrage (ddl-auto=update).
 */
@Entity
@Data
@Table(name = "fiches_etape",
        uniqueConstraints = @UniqueConstraint(columnNames = {"commande_id", "code"}))
@NoArgsConstructor
public class FicheEtape {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne
    @JoinColumn(name = "commande_id", nullable = false)
    private Commande commande;

    /** Code de la fiche dans la configuration (« DIAGNOSTIC », « RENDEZ_VOUS »…). */
    @Column(nullable = false, length = 40)
    private String code;

    /** L'étape de la commande à laquelle la fiche était rattachée au moment de la saisie. */
    @Column(length = 40)
    private String etape;

    /** Qui a rempli : CLIENT, PRESTATAIRE, AGENT ou ADMIN. */
    @Column(name = "role_acteur", length = 20)
    private String roleActeur;

    @Column(name = "acteur_id")
    private Long acteurId;

    /** Les valeurs saisies, en JSON. */
    @Column(name = "donnees_json", columnDefinition = "TEXT")
    private String donnees;

    /** La définition de la fiche au moment de la saisie, en JSON (copie figée de la Couche 2). */
    @Column(name = "definition_json", columnDefinition = "TEXT")
    private String definition;

    @Column
    private LocalDateTime dateCreation = LocalDateTime.now();

    @Column
    private LocalDateTime dateMiseAJour = LocalDateTime.now();
}