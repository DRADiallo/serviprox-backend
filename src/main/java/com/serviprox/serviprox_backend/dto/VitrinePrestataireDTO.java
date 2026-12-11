package com.serviprox.serviprox_backend.dto;

import lombok.Data;

import java.util.List;

/**
 * Une carte de la liste « vitrine » côté client.
 *
 * Les clés historiques (id, nomCommercial, adresse, zone, noteMoyenne,
 * typeService) gardent le même nom que dans PrestataireDTO : la fiche et la
 * commande existantes continuent donc de fonctionner sans changement.
 * Le reste est DÉRIVÉ de la base — rien n'est écrit en dur.
 */
@Data
public class VitrinePrestataireDTO {

    // ── Clés historiques (identiques à PrestataireDTO) ──
    private Long id;
    private String nomCommercial;
    private String adresse;
    private String zone;
    private Double noteMoyenne;
    private String typeService;

    // Ouvert MAINTENANT : disponible (interrupteur du prestataire) ET dans ses
    // horaires d'ouverture quand il en a renseigné. Sans horaires : = disponible.
    private Boolean ouvert;

    // ── Vitrine ──
    private Integer nombreAvis;            // nombre d'évaluations
    private Boolean disponible;            // interrupteur « Disponible / Indisponible » du prestataire
    private String description;            // saisie par le prestataire (nullable)
    private Integer delaiHeures;           // saisi par le prestataire (nullable)
    private Double prixMinimal;            // plus bas prix de ses prestations (null si aucun)
    private List<String> categoriesTags;   // Express / Domicile / Atelier

    // ── Contact et horaires ──
    private String telephone;              // numéro saisi à l'inscription (nullable)
    private String horaireLibelle;         // « Ferme à 19h », « Ouvre demain à 8h » (null sans horaires)
    private String horairesResume;         // « Lun–Sam : 7h00 – 19h00 · Dim : fermé » (null sans horaires)

    // ── Position de l'atelier (carte, distance, itinéraire) ──
    private Double latitude;               // null = non renseignée
    private Double longitude;
}