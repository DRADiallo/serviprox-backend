package com.serviprox.serviprox_backend.dto;

import lombok.Data;

import java.time.LocalDate;
import java.util.List;

@Data
public class CommandeDTO {
    private Long id;
    private String statut;
    private Double montantTotal;
    private LocalDate dateCommande;

    // ─── modeDepot (était "motDepot" — corrigé) ─────────────────────────
    private String modeDepot;

    // ─── IDs pour navigation Flutter ─────────────────────────────────────
    private Long prestataireId;   // permet au client de re-fetcher la config prestataire
    private Long clientId;

    private String nomPrestataire;
    private String nomClient;
    private String telephoneClient;
    private Long agentCollecteId;
    private String nomAgentCollecte;
    private String telephoneAgentCollecte;
    private Long agentLivraisonId;
    private String nomAgentLivraison;
    private String telephoneAgentLivraison;
    private String descriptionColis;
    private List<LigneCommandeDTO> lignes;

    // Prix
    private Double prixParTypePrestations;
    private Double prixCourseCollecte;
    private Double prixCourseLivraison;
    private String detailPrixReel;
    private Boolean prixAccepteClient;

    // ─── ÉTAPE COURANTE (Couche 2 — workflow métier) ─────────────────────
    // null si statut = CREE ou CONFIRMEE
    // Ex pressing : "collecte" | "traitement" | "livraison"
    private String etapeCourante;

    // ─── ÉTAPES EFFECTIVES (snapshot au moment de la commande) ───────────
    // Ex: ["CREE","CONFIRMEE","reception","traitement","restitution","CLOTUREE"]
    // Flutter l'utilise pour afficher la barre de progression de la commande
    private String etapesEffectives;

    private Boolean devisEnAttente;

    // Mode paiement snapshot — lu par Flutter pour afficher le bon flow
    private Boolean acceptePaiementEnLigne;

    // Choix du client avant le paiement : true = livraison à domicile, false = retrait, null = pas encore choisi
    private Boolean livraisonDemandee;


    // Règles du constat (JSON, copie figée) lues par Flutter ; null → règles neutres
    private String constatQuantite;

    // Trace du paiement : lue depuis Paiement, alimente le reçu côté client
    private String operateurPaiement;   // WAVE | ORANGE_MONEY | YAS | ESPECES
    private String transactionId;       // référence opérateur (null en espèces)
    private Double montantPaye;
    private String datePaiement;

    private String dateHeureCommande;   // ISO-8601 : date + heure de la commande// ISO-8601
}