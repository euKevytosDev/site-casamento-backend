package com.casamento.backend.controller;

import com.casamento.backend.config.SiteContext;
import com.casamento.backend.model.FamiliaConvidada;
import com.casamento.backend.model.MembroFamiliaConvidada;
import com.casamento.backend.model.PresencaCasamento;
import com.casamento.backend.model.Site;
import com.casamento.backend.repository.FamiliaConvidadaRepository;
import com.casamento.backend.repository.PresencaRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.text.Collator;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@RestController
@RequestMapping("/api/presenca")
@CrossOrigin(origins = "*")
public class PresencaController {

    private static final int MAX_MEMBROS = 40;

    @Autowired
    private PresencaRepository presencaRepository;

    @Autowired
    private FamiliaConvidadaRepository familiaConvidadaRepository;

    /** Site da request atual (vindo do header X-Site-Id via SiteFilter). */
    private Site siteAtual() {
        return SiteContext.get();
    }

    /**
     * Lista famílias convidadas do site (só id/nome/status).
     * Se o casal cadastrou famílias, o site público usa RSVP bloqueado.
     */
    @GetMapping("/familias")
    @Transactional(readOnly = true)
    public ResponseEntity<?> listarFamilias() {
        Site site = siteAtual();
        if (site == null) {
            return ResponseEntity.badRequest()
                    .body("Informe o header X-Site-Id com o slug do casamento (ex: rafaekevin).");
        }

        List<FamiliaConvidada> familias = familiaConvidadaRepository.findBySiteIdOrderByNomeAsc(site.getId());
        Collator collator = Collator.getInstance(Locale.forLanguageTag("pt-BR"));
        collator.setStrength(Collator.PRIMARY);
        familias.sort((a, b) -> collator.compare(
                a.getNome() == null ? "" : a.getNome(),
                b.getNome() == null ? "" : b.getNome()
        ));

        List<Map<String, Object>> out = new ArrayList<>();
        for (FamiliaConvidada f : familias) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", f.getId());
            item.put("nome", f.getNome());
            item.put("jaRespondida", f.isJaRespondida());
            out.add(item);
        }
        return ResponseEntity.ok(Map.of(
                "modoBloqueado", !out.isEmpty(),
                "familias", out
        ));
    }

    /** Detalhe de uma família com membros pré-cadastrados. */
    @GetMapping("/familias/{id}")
    @Transactional(readOnly = true)
    public ResponseEntity<?> detalheFamilia(@PathVariable Long id) {
        Site site = siteAtual();
        if (site == null) {
            return ResponseEntity.badRequest()
                    .body("Informe o header X-Site-Id com o slug do casamento (ex: rafaekevin).");
        }

        FamiliaConvidada familia = familiaConvidadaRepository
                .findByIdAndSiteIdWithMembros(id, site.getId())
                .orElse(null);
        if (familia == null) {
            return ResponseEntity.notFound().build();
        }

        List<Map<String, Object>> membros = new ArrayList<>();
        for (MembroFamiliaConvidada m : familia.getMembros()) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", m.getId());
            item.put("nome", m.getNome());
            item.put("idade", m.getIdade());
            membros.add(item);
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", familia.getId());
        out.put("nome", familia.getNome());
        out.put("jaRespondida", familia.isJaRespondida());
        out.put("membros", membros);
        return ResponseEntity.ok(out);
    }

    /**
     * Confirma presença.
     *
     * Modo bloqueado (quando o site tem famílias cadastradas):
     * body = { familiaId, membros: [{ membroId, confirmado }] }
     * Só aceita membros da lista convidada — sem nome avulso.
     *
     * Modo livre (sites sem famílias):
     * body = [ { nomeConvidado, idade, confirmado }, ... ] (legado)
     */
    @PostMapping("/confirmar-familia")
    @Transactional
    public ResponseEntity<?> confirmarPresencaFamilia(@RequestBody Object body) {
        Site site = siteAtual();
        if (site == null) {
            return ResponseEntity.badRequest()
                    .body("Informe o header X-Site-Id com o slug do casamento (ex: rafaekevin).");
        }

        long qtdFamilias = familiaConvidadaRepository.countBySiteId(site.getId());
        if (qtdFamilias > 0) {
            return confirmarModoBloqueado(site, body);
        }
        return confirmarModoLivre(site, body);
    }

    @SuppressWarnings("unchecked")
    private ResponseEntity<?> confirmarModoBloqueado(Site site, Object body) {
        if (!(body instanceof Map<?, ?> rawMap)) {
            return ResponseEntity.badRequest()
                    .body("Selecione a família convidada para confirmar a presença.");
        }
        Map<String, Object> map = (Map<String, Object>) rawMap;

        Long familiaId = asLong(map.get("familiaId"));
        if (familiaId == null) {
            return ResponseEntity.badRequest().body("Informe a família convidada.");
        }

        FamiliaConvidada familia = familiaConvidadaRepository
                .findByIdAndSiteIdWithMembros(familiaId, site.getId())
                .orElse(null);
        if (familia == null) {
            return ResponseEntity.badRequest().body("Família não encontrada neste casamento.");
        }
        if (familia.isJaRespondida()) {
            return ResponseEntity.badRequest()
                    .body("Esta família já confirmou a presença. Se precisar alterar, fale com os noivos.");
        }

        Object membrosRaw = map.get("membros");
        if (!(membrosRaw instanceof List<?> listaMembros) || listaMembros.isEmpty()) {
            return ResponseEntity.badRequest().body("Informe os membros da família.");
        }
        if (listaMembros.size() > MAX_MEMBROS) {
            return ResponseEntity.badRequest().body("Limite de " + MAX_MEMBROS + " convidados por confirmação.");
        }

        Map<Long, MembroFamiliaConvidada> porId = new HashMap<>();
        for (MembroFamiliaConvidada m : familia.getMembros()) {
            porId.put(m.getId(), m);
        }
        if (porId.isEmpty()) {
            return ResponseEntity.badRequest().body("Esta família ainda não tem membros cadastrados.");
        }

        Set<Long> vistos = new HashSet<>();
        List<PresencaCasamento> novos = new ArrayList<>();

        for (Object item : listaMembros) {
            if (!(item instanceof Map<?, ?> mRaw)) {
                return ResponseEntity.badRequest().body("Formato inválido nos membros.");
            }
            Map<String, Object> m = (Map<String, Object>) mRaw;
            Long membroId = asLong(m.get("membroId"));
            if (membroId == null || !porId.containsKey(membroId)) {
                return ResponseEntity.badRequest()
                        .body("Só é possível confirmar membros da lista convidada.");
            }
            if (!vistos.add(membroId)) {
                continue;
            }

            MembroFamiliaConvidada convidado = porId.get(membroId);
            PresencaCasamento p = new PresencaCasamento();
            p.setNomeConvidado(convidado.getNome());
            p.setIdade(convidado.getIdade());
            p.setConfirmado(asBoolean(m.get("confirmado"), true));
            p.setSite(site);
            p.setFamiliaId(familia.getId());
            p.setMembroId(convidado.getId());
            novos.add(p);
        }

        // Garante que todos os membros pré-cadastrados entrem na resposta
        // (quem não veio no body fica como "vai" por padrão)
        for (MembroFamiliaConvidada convidado : familia.getMembros()) {
            if (vistos.contains(convidado.getId())) {
                continue;
            }
            PresencaCasamento p = new PresencaCasamento();
            p.setNomeConvidado(convidado.getNome());
            p.setIdade(convidado.getIdade());
            p.setConfirmado(true);
            p.setSite(site);
            p.setFamiliaId(familia.getId());
            p.setMembroId(convidado.getId());
            novos.add(p);
        }

        familia.setRespondidoEm(Instant.now());
        familiaConvidadaRepository.save(familia);
        presencaRepository.saveAll(novos);

        return ResponseEntity.ok(Map.of(
                "mensagem", "Presença da família confirmada com sucesso!",
                "total", novos.size()
        ));
    }

    @SuppressWarnings("unchecked")
    private ResponseEntity<?> confirmarModoLivre(Site site, Object body) {
        List<Map<String, Object>> listaFamilia;
        if (body instanceof List<?> lista) {
            listaFamilia = new ArrayList<>();
            for (Object item : lista) {
                if (item instanceof Map<?, ?> m) {
                    listaFamilia.add((Map<String, Object>) m);
                }
            }
        } else {
            return ResponseEntity.badRequest().body("Informe ao menos um convidado.");
        }

        if (listaFamilia.isEmpty()) {
            return ResponseEntity.badRequest().body("Informe ao menos um convidado.");
        }
        if (listaFamilia.size() > MAX_MEMBROS) {
            return ResponseEntity.badRequest().body("Limite de " + MAX_MEMBROS + " convidados por confirmação.");
        }

        List<PresencaCasamento> novos = new ArrayList<>();
        for (Map<String, Object> raw : listaFamilia) {
            PresencaCasamento membro = new PresencaCasamento();
            membro.setNomeConvidado(asString(raw.get("nomeConvidado")));
            membro.setIdade(asInt(raw.get("idade")));
            membro.setConfirmado(asBoolean(raw.get("confirmado"), true));
            if (membro.getNomeConvidado() == null || membro.getNomeConvidado().isBlank()) {
                return ResponseEntity.badRequest().body("Cada convidado precisa de nome.");
            }
            membro.setSite(site);
            novos.add(membro);
        }

        presencaRepository.saveAll(novos);
        return ResponseEntity.ok("Presença da família confirmada com sucesso!");
    }

    private static String asString(Object v) {
        return v == null ? "" : String.valueOf(v).trim();
    }

    private static Integer asInt(Object v) {
        if (v == null) return null;
        try {
            return Integer.valueOf(String.valueOf(v).trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static Long asLong(Object v) {
        if (v == null) return null;
        try {
            if (v instanceof Number n) return n.longValue();
            String s = String.valueOf(v).trim();
            if (s.isBlank()) return null;
            return Long.valueOf(s);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static boolean asBoolean(Object v, boolean padrao) {
        if (v == null) return padrao;
        if (v instanceof Boolean b) return b;
        return Boolean.parseBoolean(String.valueOf(v));
    }
}
