package com.serviprox.serviprox_backend.dto;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Une mission de terrain, prête à être affichée : tout ce que l'application a besoin de savoir,
 * déjà mis en forme par le serveur à partir de la Couche 2 du service de la commande.
 *
 * L'application n'a donc JAMAIS à connaître le service (pressing, réparation, soins…) :
 * elle affiche « libelle », « etapes », « cibleCourante », « pointCourant » tels quels.
 */
@Data
public class MissionAgentDTO {

    // ── Identité de la mission ───────────────────────────────────
    private Long affectationId;
    private Long commandeId;
    /** Code du type de mission (stocké dans Affectation.typeAffectation). */
    private String typeMission;
    private String libelle;
    private String icone;
    private String couleur;
    private String consignes;
    /** Étape de commande à laquelle la mission correspond d'habitude (information). */
    private String etapeCommande;
    /** Nom du service tel que le prestataire l'a configuré (information d'en-tête). */
    private String libelleService;

    // ── Où en est la mission ─────────────────────────────────────
    /** EN_ATTENTE (à accepter), CONFIRMEE, EN_COURS, TERMINEE, REFUSEE. */
    private String statut;
    /** Code de la dernière étape validée ; null si aucune. */
    private String etapeCourante;
    /** Position de la dernière étape validée (0 = première) ; −1 si aucune. */
    private Integer indexEtape = -1;
    /** Code de l'étape à valider ensuite ; null si la mission est terminée ou refusée. */
    private String prochaineEtape;
    /** Où l'agent se dirige pour valider l'étape suivante : CLIENT, PRESTATAIRE ou null. */
    private String cibleCourante;
    private List<EtapeDTO> etapes = new ArrayList<>();
    private LocalDateTime dateAffectation;
    private LocalDateTime debutMission;
    private LocalDateTime finMission;
    private Integer ordrePassage;
    private String zoneGeographique;

    // ── Lieux et personnes ───────────────────────────────────────
    private LieuDTO lieuClient;
    private LieuDTO lieuPrestataire;
    /** Le lieu de la cible courante (lieuClient ou lieuPrestataire) ; null si la mission est finie. */
    private LieuDTO pointCourant;
    private ContactDTO client;
    private ContactDTO prestataire;
    /** L'agent et sa dernière position connue. */
    private PositionDTO agent;

    // ── La commande ──────────────────────────────────────────────
    private String statutCommande;
    private String etapeCommandeCourante;
    private String contenu;
    private String modeDepot;
    private Double montantTotal;

    /** Une étape de la mission, avec son état. */
    @Data
    public static class EtapeDTO {
        private String code;
        private String libelle;
        private String cible;
        private boolean arrivee;
        private String preuve;
        private boolean preuveObligatoire;
        private boolean chrono;
        private boolean fait;
        private LocalDateTime faitLe;
    }

    /**
     * Un lieu. « precision » dit ce qu'on sait :
     *   EXACTE  coordonnées précises (épingle posée sur la carte)
     *   COMPTE  coordonnées enregistrées sur le compte du client
     *   ADRESSE texte seulement : l'application peut chercher le lieu sur la carte
     *   AUCUNE  rien de connu
     */
    @Data
    public static class LieuDTO {
        private String nom;
        private String telephone;
        private String adresse;
        private String repere;
        private Double latitude;
        private Double longitude;
        private String precision = "AUCUNE";
        private String origine;
    }

    @Data
    public static class ContactDTO {
        private Long id;
        private String nom;
        private String telephone;
    }

    @Data
    public static class PositionDTO {
        private Long id;
        private String nom;
        private String telephone;
        private Double latitude;
        private Double longitude;
    }
}