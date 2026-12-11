package com.serviprox.serviprox_backend.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * Profil public saisi par le prestataire (corps du PUT et réponse du GET).
 * null = non renseigné. Le PUT remplace le profil entier : un champ absent est effacé.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ProfilVitrineDTO {

    private String description;             // 80 caractères maximum
    private Integer delaiHeures;            // en heures, 999 maximum
    private List<HoraireJourDTO> horaires;  // 7 jours (lundi → dimanche) ; null = non renseignés
    private Double latitude;                // position de l'atelier ; null = non renseignée
    private Double longitude;               // (latitude et longitude vont ensemble)
}