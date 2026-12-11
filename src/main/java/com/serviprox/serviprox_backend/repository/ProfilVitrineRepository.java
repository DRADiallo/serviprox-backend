package com.serviprox.serviprox_backend.repository;

import com.serviprox.serviprox_backend.entity.ProfilVitrine;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface ProfilVitrineRepository extends JpaRepository<ProfilVitrine, Long> {
    // L'identifiant EST celui du prestataire : findById / findAllById suffisent.
}
