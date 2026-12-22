package com.serviprox.serviprox_backend.dto;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * DTO Evaluation — note et feedback client
 *
 *commandeId et dateEvaluation : ajoutés pour l'écran « Mes évaluations » du client
 * (savoir quelles commandes clôturées ont déjà reçu un avis, et quand).
 */
@Data
public class EvaluationDTO {
    private Long id;
    private Long clientId;
    private String nomClient;
    private Long prestataireId;
    private String nomPrestataire;
    private Long commandeId;
    private Integer note;
    private String commentaire;
    private LocalDateTime dateEvaluation;
}
