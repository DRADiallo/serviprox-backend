package com.serviprox.serviprox_backend.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Horaire d'ouverture d'UN jour de la semaine.
 *
 *   jour   : 1 = lundi … 7 = dimanche (numérotation ISO)
 *   ouvert : false = fermé ce jour-là (de et a sont alors ignorés)
 *   de, a  : heures locales au format « HH:mm » (ex. « 08:00 », « 19:30 »)
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class HoraireJourDTO {

    private Integer jour;
    private Boolean ouvert;
    private String de;
    private String a;
}