package com.serviprox.serviprox_backend.repository;

import com.serviprox.serviprox_backend.entity.LieuCommande;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface LieuCommandeRepository extends JpaRepository<LieuCommande, Long> {

    /** Le lieu d'une commande (un seul par commande). */
    Optional<LieuCommande> findByCommandeId(Long commandeId);
}