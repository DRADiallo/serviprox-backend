package com.serviprox.serviprox_backend.entity;


import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Entity
@Data
@Table(name = "evaluations")
@NoArgsConstructor
@AllArgsConstructor
public class Evaluation {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Integer note; // 1 à 5

    // 255 caractères au maximum (colonne texte courte) : EvaluationService le vérifie
    @Column
    private String commentaire;

    @Column
    private LocalDateTime dateEvaluation = LocalDateTime.now();

    // ─── Commande clôturée que cet avis concerne ───────────────────────────
    // Règle de référence (Couche 1, valable pour tous les services) :
    // UNE seule évaluation par commande, et seulement une fois la commande clôturée.
    // Colonne facultative : les avis créés avant l'ajout de ce champ n'ont pas de commande.
    @Column(name = "commande_id")
    private Long commandeId;

    @ManyToOne
    @JoinColumn(name = "client_id")
    private Client client;

    @ManyToOne
    @JoinColumn(name = "prestataire_id")
    private Prestataire prestataire;

}
