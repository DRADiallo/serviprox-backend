package com.serviprox.serviprox_backend.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * Profil public (« vitrine ») d'un prestataire : ce que le client lit sur la
 * carte avant de commander. Saisi par le prestataire lui-même.
 *
 * Volontairement séparé de ConfigPrestataire :
 *   - ConfigPrestataire (Couche 2) = COMMENT le service fonctionne
 *                                    (prestations, prix, options, étapes) ;
 *   - ProfilVitrine                = COMMENT il se PRÉSENTE (texte, délai,
 *                                    horaires d'ouverture, position).
 *
 * Une ligne par prestataire (même identifiant). Pas de ligne = rien saisi
 * pour l'instant : la carte masque simplement ces informations.
 * Les colonnes ajoutées plus tard (horaires, latitude, longitude) sont créées
 * toutes seules par « ddl-auto: update » ; les lignes existantes y restent à null.
 */
@Entity
@Data
@Table(name = "profils_vitrine")
@NoArgsConstructor
@AllArgsConstructor
public class ProfilVitrine {

    // Identifiant du prestataire (relation 1-1, sans clé générée)
    @Id
    @Column(name = "prestataire_id")
    private Long prestataireId;

    // Présentation courte : « Spécialiste habits de fête et costumes »
    @Column(columnDefinition = "TEXT")
    private String description;

    // Délai habituel de traitement, en heures : 24, 48, 72…
    @Column(name = "delai_heures")
    private Integer delaiHeures;

    // Horaires d'ouverture au format JSON, du lundi (1) au dimanche (7) :
    //   [{"jour":1,"ouvert":true,"de":"08:00","a":"19:00"}, …, {"jour":7,"ouvert":false}]
    // null = le prestataire n'a pas renseigné d'horaires
    @Column(columnDefinition = "TEXT")
    private String horaires;

    // Position GPS de l'atelier (carte, distance, itinéraire) ; null = non renseignée
    private Double latitude;
    private Double longitude;

    @Column(name = "mis_a_jour_le")
    private LocalDateTime misAJourLe = LocalDateTime.now();
}