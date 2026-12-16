package com.serviprox.serviprox_backend.repository;

import com.serviprox.serviprox_backend.entity.FicheEtape;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface FicheEtapeRepository extends JpaRepository<FicheEtape, Long> {

    /** Toutes les fiches enregistrées d'une commande. */
    List<FicheEtape> findByCommandeId(Long commandeId);

    /** Une fiche précise d'une commande (au plus une). */
    Optional<FicheEtape> findByCommandeIdAndCode(Long commandeId, String code);

    /** Les fiches de toutes les commandes d'un prestataire (pour son agenda). */
    List<FicheEtape> findByCommandePrestataireId(Long prestataireId);
}