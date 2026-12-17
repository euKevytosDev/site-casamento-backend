package com.casamento.backend.controller;

import com.casamento.backend.config.SiteContext;
import com.casamento.backend.model.HistoricoCompraCota;
import com.casamento.backend.model.PresenteCasamento;
import com.casamento.backend.model.Site;
import com.casamento.backend.repository.HistoricoCompraRepository;
import com.casamento.backend.repository.PresenteRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin/historico-compras")
@CrossOrigin(origins = "*")
public class AdminHistoricoCompraController {

    @Autowired
    private HistoricoCompraRepository historicoCompraRepository;

    @Autowired
    private PresenteRepository presenteRepository;

    private Site siteAtual() {
        return SiteContext.get();
    }

    private ResponseEntity<?> semSite() {
        return ResponseEntity.badRequest()
                .body("Informe o header X-Site-Id com o slug do casamento (ex: rafaekevin).");
    }

    @GetMapping
    public ResponseEntity<?> listarTodos() {
        Site site = siteAtual();
        if (site == null) {
            return semSite();
        }
        return ResponseEntity.ok(
                historicoCompraRepository.findBySiteIdOrderByDataCompraDesc(site.getId())
        );
    }

    /**
     * Remove um registro do histórico e devolve as cotas ao presente (se ainda existir).
     */
    @DeleteMapping("/{id}")
    @Transactional
    public ResponseEntity<?> excluir(@PathVariable Long id) {
        Site site = siteAtual();
        if (site == null) {
            return semSite();
        }

        HistoricoCompraCota historico = historicoCompraRepository
                .findByIdAndSiteId(id, site.getId())
                .orElse(null);
        if (historico == null) {
            return ResponseEntity.notFound().build();
        }

        if (historico.getPresenteId() != null) {
            PresenteCasamento presente = presenteRepository.findById(historico.getPresenteId()).orElse(null);
            if (presente != null
                    && presente.getSite() != null
                    && site.getId().equals(presente.getSite().getId())) {
                int vendidas = presente.getCotasVendidas() != null ? presente.getCotasVendidas() : 0;
                int qtd = historico.getQuantidade() != null ? historico.getQuantidade() : 0;
                presente.setCotasVendidas(Math.max(0, vendidas - qtd));
                presente.atualizarStatusComprado();
                presenteRepository.save(presente);
            }
        }

        historicoCompraRepository.delete(historico);
        return ResponseEntity.noContent().build();
    }
}
