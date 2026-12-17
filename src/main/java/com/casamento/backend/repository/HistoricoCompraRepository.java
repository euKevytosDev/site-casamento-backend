package com.casamento.backend.repository;

import com.casamento.backend.model.HistoricoCompraCota;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface HistoricoCompraRepository extends JpaRepository<HistoricoCompraCota, Long> {
    @Query("""
        SELECT h FROM HistoricoCompraCota h
        WHERE h.presenteId IN (
            SELECT p.id FROM PresenteCasamento p WHERE p.site.id = :siteId
        )
        ORDER BY h.dataCompra DESC
        """)
    List<HistoricoCompraCota> findBySiteIdOrderByDataCompraDesc(@Param("siteId") Long siteId);

    @Query("""
        SELECT h FROM HistoricoCompraCota h
        WHERE h.id = :id AND h.presenteId IN (
            SELECT p.id FROM PresenteCasamento p WHERE p.site.id = :siteId
        )
        """)
    Optional<HistoricoCompraCota> findByIdAndSiteId(@Param("id") Long id, @Param("siteId") Long siteId);

}
