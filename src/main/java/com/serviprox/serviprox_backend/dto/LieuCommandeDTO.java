package com.serviprox.serviprox_backend.dto;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * Lieu où le client est servi pour une commande.
 * Sert de corps au PUT /api/mission-agent/commande/{id}/lieu et de réponse au GET.
 * Les champs « commandeId », « origine » et « dateMiseAJour » sont fixés par le serveur.
 */
@Data
public class LieuCommandeDTO {
    private Long commandeId;
    private String adresse;
    private Double latitude;
    private Double longitude;
    private String repere;
    private String origine;
    private LocalDateTime dateMiseAJour;
}