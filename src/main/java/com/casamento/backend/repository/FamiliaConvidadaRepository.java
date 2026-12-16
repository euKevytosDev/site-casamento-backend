package com.casamento.backend.repository;

import com.casamento.backend.model.FamiliaConvidada;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface FamiliaConvidadaRepository extends JpaRepository<FamiliaConvidada, Long> {

    List<FamiliaConvidada> findBySiteIdOrderByNomeAsc(Long siteId);

    @Query("SELECT DISTINCT f FROM FamiliaConvidada f LEFT JOIN FETCH f.membros WHERE f.site.id = :siteId")
    List<FamiliaConvidada> findBySiteIdWithMembros(@Param("siteId") Long siteId);

    @Query("SELECT f FROM FamiliaConvidada f LEFT JOIN FETCH f.membros WHERE f.id = :id AND f.site.id = :siteId")
    Optional<FamiliaConvidada> findByIdAndSiteIdWithMembros(@Param("id") Long id, @Param("siteId") Long siteId);

    Optional<FamiliaConvidada> findByIdAndSiteId(Long id, Long siteId);

    long countBySiteId(Long siteId);
}
