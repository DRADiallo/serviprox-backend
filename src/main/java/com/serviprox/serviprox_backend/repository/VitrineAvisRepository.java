package com.serviprox.serviprox_backend.repository;

import com.serviprox.serviprox_backend.entity.Evaluation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * Lecture seule des évaluations pour la vitrine (nombre d'avis).
 * Dépôt séparé de EvaluationRepository : le code existant n'est pas touché.
 */
@Repository
public interface VitrineAvisRepository extends JpaRepository<Evaluation, Long> {

    // Nombre d'avis d'UN prestataire
    long countByPrestataireId(Long prestataireId);

    // Nombre d'avis de TOUS les prestataires en UNE requête
    // (évite une requête par carte dans la liste) → lignes [prestataireId, nombre]
    @Query("select e.prestataire.id, count(e) from Evaluation e group by e.prestataire.id")
    List<Object[]> compterParPrestataire();
}
