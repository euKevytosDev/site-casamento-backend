package com.casamento.backend.controller;

import com.casamento.backend.config.SiteContext;
import com.casamento.backend.model.FamiliaConvidada;
import com.casamento.backend.model.MembroFamiliaConvidada;
import com.casamento.backend.model.Site;
import com.casamento.backend.repository.FamiliaConvidadaRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.text.Collator;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@RestController
@RequestMapping("/api/admin/familias")
@CrossOrigin(origins = "*")
public class AdminFamiliaController {

    private static final int MAX_MEMBROS = 40;

    @Autowired
    private FamiliaConvidadaRepository familiaConvidadaRepository;

    private Site siteAtual() {
        return SiteContext.get();
    }

    private ResponseEntity<?> semSite() {
        return ResponseEntity.badRequest()
                .body("Informe o header X-Site-Id com o slug do casamento (ex: rafaekevin).");
    }

    @GetMapping
    @Transactional(readOnly = true)
    public ResponseEntity<?> listar() {
        Site site = siteAtual();
        if (site == null) return semSite();

        List<FamiliaConvidada> familias = familiaConvidadaRepository.findBySiteIdWithMembros(site.getId());
        Collator collator = Collator.getInstance(Locale.forLanguageTag("pt-BR"));
        collator.setStrength(Collator.PRIMARY);
        familias.sort((a, b) -> collator.compare(
                a.getNome() == null ? "" : a.getNome(),
                b.getNome() == null ? "" : b.getNome()
        ));

        List<Map<String, Object>> out = new ArrayList<>();
        for (FamiliaConvidada f : familias) {
            out.add(toDto(f));
        }
        return ResponseEntity.ok(out);
    }

    @PostMapping
    @Transactional
    public ResponseEntity<?> criar(@RequestBody Map<String, Object> body) {
        Site site = siteAtual();
        if (site == null) return semSite();

        String nome = str(body.get("nome"));
        if (nome.isBlank()) {
            return ResponseEntity.badRequest().body("Informe o nome da família.");
        }

        FamiliaConvidada familia = new FamiliaConvidada();
        familia.setSite(site);
        familia.setNome(nome);
        aplicarMembros(familia, body.get("membros"));

        try {
            familiaConvidadaRepository.save(familia);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body("Já existe uma família com esse nome.");
        }
        return ResponseEntity.ok(toDto(familia));
    }

    @PutMapping("/{id}")
    @Transactional
    public ResponseEntity<?> atualizar(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        Site site = siteAtual();
        if (site == null) return semSite();

        FamiliaConvidada familia = familiaConvidadaRepository
                .findByIdAndSiteIdWithMembros(id, site.getId())
                .orElse(null);
        if (familia == null) {
            return ResponseEntity.notFound().build();
        }

        String nome = str(body.get("nome"));
        if (!nome.isBlank()) {
            familia.setNome(nome);
        }
        if (body.containsKey("membros")) {
            familia.getMembros().clear();
            aplicarMembros(familia, body.get("membros"));
        }

        try {
            familiaConvidadaRepository.save(familia);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body("Já existe uma família com esse nome.");
        }
        return ResponseEntity.ok(toDto(familia));
    }

    @DeleteMapping("/{id}")
    @Transactional
    public ResponseEntity<?> excluir(@PathVariable Long id) {
        Site site = siteAtual();
        if (site == null) return semSite();

        FamiliaConvidada familia = familiaConvidadaRepository
                .findByIdAndSiteId(id, site.getId())
                .orElse(null);
        if (familia == null) {
            return ResponseEntity.notFound().build();
        }
        familiaConvidadaRepository.delete(familia);
        return ResponseEntity.noContent().build();
    }

    /** Permite o casal liberar a família para confirmar de novo. */
    @PostMapping("/{id}/reabrir")
    @Transactional
    public ResponseEntity<?> reabrir(@PathVariable Long id) {
        Site site = siteAtual();
        if (site == null) return semSite();

        FamiliaConvidada familia = familiaConvidadaRepository
                .findByIdAndSiteId(id, site.getId())
                .orElse(null);
        if (familia == null) {
            return ResponseEntity.notFound().build();
        }
        familia.setRespondidoEm(null);
        familiaConvidadaRepository.save(familia);
        return ResponseEntity.ok(Map.of("ok", true, "mensagem", "Família liberada para confirmar de novo."));
    }

    @SuppressWarnings("unchecked")
    private void aplicarMembros(FamiliaConvidada familia, Object membrosRaw) {
        if (!(membrosRaw instanceof List<?> lista)) {
            return;
        }
        int ordem = 0;
        for (Object item : lista) {
            if (ordem >= MAX_MEMBROS) break;
            if (!(item instanceof Map<?, ?> mRaw)) continue;
            Map<String, Object> m = (Map<String, Object>) mRaw;
            String nome = str(m.get("nome"));
            if (nome.isBlank()) continue;

            MembroFamiliaConvidada membro = new MembroFamiliaConvidada();
            membro.setFamilia(familia);
            membro.setNome(nome);
            membro.setIdade(asInt(m.get("idade")));
            membro.setOrdem(ordem++);
            familia.getMembros().add(membro);
        }
    }

    private Map<String, Object> toDto(FamiliaConvidada f) {
        List<Map<String, Object>> membros = new ArrayList<>();
        for (MembroFamiliaConvidada m : f.getMembros()) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", m.getId());
            item.put("nome", m.getNome());
            item.put("idade", m.getIdade());
            item.put("ordem", m.getOrdem());
            membros.add(item);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", f.getId());
        out.put("nome", f.getNome());
        out.put("jaRespondida", f.isJaRespondida());
        out.put("respondidoEm", f.getRespondidoEm());
        out.put("membros", membros);
        out.put("totalMembros", membros.size());
        return out;
    }

    private static String str(Object v) {
        return v == null ? "" : String.valueOf(v).trim();
    }

    private static Integer asInt(Object v) {
        if (v == null) return null;
        try {
            String s = String.valueOf(v).trim();
            if (s.isBlank()) return null;
            return Integer.valueOf(s);
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
