package com.casamento.backend.repository;

import com.casamento.backend.model.MembroFamiliaConvidada;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface MembroFamiliaConvidadaRepository extends JpaRepository<MembroFamiliaConvidada, Long> {

    Optional<MembroFamiliaConvidada> findByIdAndFamiliaId(Long id, Long familiaId);
}
