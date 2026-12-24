package com.serviprox.serviprox_backend.repository;

import com.serviprox.serviprox_backend.entity.CodeReinitialisation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Optional;

public interface CodeReinitialisationRepository
        extends JpaRepository<CodeReinitialisation, Long> {

    // Le dernier code demandé pour ce compte (le seul qui compte)
    Optional<CodeReinitialisation> findFirstByActeurIdOrderByCreeLeDesc(Long acteurId);

    // Combien de codes demandés pour ce compte depuis cette heure-là ?
    long countByActeurIdAndCreeLeAfter(Long acteurId, LocalDateTime depuis);

    // Après un changement réussi : on efface tout ce qui concerne ce compte
    @Transactional
    void deleteByActeurId(Long acteurId);

    // Ménage : les codes de plus d'une journée, pour tous les comptes
    @Transactional
    void deleteByCreeLeBefore(LocalDateTime limite);
}