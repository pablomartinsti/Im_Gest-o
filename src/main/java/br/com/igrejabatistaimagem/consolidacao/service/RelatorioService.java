package br.com.igrejabatistaimagem.consolidacao.service;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import br.com.igrejabatistaimagem.consolidacao.dto.response.*;
import br.com.igrejabatistaimagem.consolidacao.dto.response.AtendimentosRelatorioResponse.EventosNoPeriodo;
import br.com.igrejabatistaimagem.consolidacao.enums.TipoOrigemFormulario;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class RelatorioService {
    private static final ZoneId FUSO = ZoneId.of("America/Sao_Paulo");
    private final JdbcClient jdbc;

    public PessoasRelatorioResponse pessoas(LocalDate inicio, LocalDate fim, TipoOrigemFormulario tipo, UUID origem) {
        var p = periodo(inicio, fim, tipo, origem);
        var totais = jdbc.sql("""
                WITH pessoas AS (
                    SELECT f.contato_id, bool_or(f.tipo_decisao = 'CONVERSAO') AS conversao,
                           bool_or(f.tipo_decisao = 'RECONCILIACAO') AS reconciliacao
                """ + filtrosFormulario(p) + """
                    AND f.contato_id IS NOT NULL GROUP BY f.contato_id
                ), primeiras AS (
                    SELECT p.*, least(c.criado_em, (
                        SELECT min(coalesce(f.data_original, f.importado_em))
                        FROM formularios f WHERE f.contato_id = p.contato_id)) AS primeira
                    FROM pessoas p JOIN contatos c ON c.id = p.contato_id
                )
                SELECT count(*) AS unicas,
                       count(*) FILTER (WHERE primeira >= :inicio AND primeira < :fim) AS novas,
                       count(*) FILTER (WHERE primeira < :inicio) AS recorrentes,
                       count(*) FILTER (WHERE conversao) AS conversoes,
                       count(*) FILTER (WHERE reconciliacao) AS reconciliacoes FROM primeiras
                """).params(p.parametros()).query((rs, n) -> new long[]{rs.getLong("unicas"), rs.getLong("novas"),
                        rs.getLong("recorrentes"), rs.getLong("conversoes"), rs.getLong("reconciliacoes")}).single();
        return new PessoasRelatorioResponse(p.inicio(), p.fim(), totais[0], totais[1], totais[2], totais[3], totais[4],
                origens(filtrosFormulario(p) + " AND f.contato_id IS NOT NULL ", true, p),
                contar("SELECT o.tipo AS chave, count(DISTINCT f.contato_id) AS total " + filtrosFormulario(p)
                        + " AND f.contato_id IS NOT NULL GROUP BY o.tipo ORDER BY o.tipo", p));
    }

    public FormulariosRelatorioResponse formularios(LocalDate inicio, LocalDate fim, TipoOrigemFormulario tipo, UUID origem) {
        var p = periodo(inicio, fim, tipo, origem);
        var totais = jdbc.sql("""
                SELECT count(*) AS recebidos,
                       count(*) FILTER (WHERE f.origem_registro = 'FORMULARIO') AS online,
                       count(*) FILTER (WHERE f.origem_registro = 'IMPORTACAO') AS importados,
                       count(*) FILTER (WHERE f.origem_registro = 'LEGADO') AS legados,
                       count(*) FILTER (WHERE f.status_triagem = 'VINCULADO') AS vinculados,
                       count(*) FILTER (WHERE f.status_triagem <> 'VINCULADO') AS pendentes
                """ + filtrosFormulario(p)).params(p.parametros()).query((rs, n) -> new long[]{
                        rs.getLong("recebidos"), rs.getLong("online"), rs.getLong("importados"), rs.getLong("legados"),
                        rs.getLong("vinculados"), rs.getLong("pendentes")}).single();
        return new FormulariosRelatorioResponse(p.inicio(), p.fim(), totais[0], totais[1], totais[2], totais[3],
                totais[4], totais[5], contar("SELECT f.status_triagem AS chave, count(*) AS total " + filtrosFormulario(p)
                        + " GROUP BY f.status_triagem ORDER BY f.status_triagem", p),
                origens(filtrosFormulario(p), false, p),
                contar("SELECT o.tipo AS chave, count(*) AS total " + filtrosFormulario(p)
                        + " GROUP BY o.tipo ORDER BY o.tipo", p));
    }

    public AtendimentosRelatorioResponse atendimentos(LocalDate inicio, LocalDate fim, TipoOrigemFormulario tipo, UUID origem) {
        var p = periodo(inicio, fim, tipo, origem);
        String coorte = " FROM atendimentos a WHERE a.criado_em >= :inicio AND a.criado_em < :fim "
                + filtroOrigemAtendimento(p);
        long criados = numero("SELECT count(*) " + coorte, p);
        var status = contar("SELECT a.status AS chave, count(*) AS total " + coorte + " GROUP BY a.status ORDER BY a.status", p);
        long falhas = numero("""
                SELECT count(*) FROM atendimentos a WHERE EXISTS (
                    SELECT 1 FROM tentativas_primeiro_disparo t WHERE t.atendimento_id = a.id
                      AND t.falhou_em >= :inicio AND t.falhou_em < :fim)
                """ + filtroOrigemAtendimento(p), p);
        var eventos = new EventosNoPeriodo(eventos("ENVIADO", p), eventos("ENTREGUE", p), eventos("LIDO", p),
                eventos("RESPONDIDO", p), falhas, acoes("INICIO_MANUAL", p), acoes("CONCLUSAO", p), acoes("ENCERRAMENTO", p));
        return new AtendimentosRelatorioResponse(p.inicio(), p.fim(), criados, status, eventos);
    }

    private long eventos(String tipo, Periodo p) {
        return jdbc.sql("""
                SELECT count(*) FROM atendimentos a WHERE EXISTS (
                    SELECT 1 FROM eventos_whatsapp e
                    WHERE e.atendimento_id = a.id AND e.tipo = :evento AND e.processado_em IS NOT NULL
                      AND e.ocorrido_em >= :inicio AND e.ocorrido_em < :fim)
                """ + filtroOrigemAtendimento(p)).params(p.parametros()).param("evento", tipo).query(Long.class).single();
    }

    private long acoes(String acao, Periodo p) {
        String filtro = switch (acao) {
            case "INICIO_MANUAL" -> "a.iniciado_manualmente AND a.iniciado_manualmente_em >= :inicio AND a.iniciado_manualmente_em < :fim";
            case "CONCLUSAO" -> "a.status = 'CONCLUIDO' AND a.encerrado_em >= :inicio AND a.encerrado_em < :fim";
            case "ENCERRAMENTO" -> "a.status = 'ENCERRADO' AND a.encerrado_em >= :inicio AND a.encerrado_em < :fim";
            default -> "FALSE";
        };
        return jdbc.sql("""
                SELECT count(*) FROM atendimentos a
                WHERE
                """ + filtro + filtroOrigemAtendimento(p))
                .params(p.parametros()).query(Long.class).single();
    }

    private long numero(String query, Periodo p) {
        return jdbc.sql(query).params(p.parametros()).query(Long.class).single();
    }

    private List<ContagemRelatorio> contar(String query, Periodo p) {
        return jdbc.sql(query).params(p.parametros())
                .query((rs, n) -> new ContagemRelatorio(rs.getString("chave"), rs.getLong("total"))).list();
    }

    private List<OrigemRelatorio> origens(String filtro, boolean pessoas, Periodo p) {
        return jdbc.sql("SELECT o.id, o.nome, o.tipo, "
                + (pessoas ? "count(DISTINCT f.contato_id)" : "count(*)") + " AS total " + filtro
                + " GROUP BY o.id, o.nome, o.tipo ORDER BY total DESC, o.nome, o.id").params(p.parametros())
                .query((rs, n) -> new OrigemRelatorio(rs.getObject("id", UUID.class), rs.getString("nome"),
                        TipoOrigemFormulario.valueOf(rs.getString("tipo")), rs.getLong("total"))).list();
    }

    private String filtrosFormulario(Periodo p) {
        StringBuilder filtro = new StringBuilder("""
                FROM formularios f JOIN origens_formulario o ON o.id = f.origem_id
                WHERE coalesce(f.data_original, f.importado_em) >= :inicio
                  AND coalesce(f.data_original, f.importado_em) < :fim
                """);
        if (p.parametros().containsKey("tipo")) {
            filtro.append(" AND o.tipo = :tipo");
        }
        if (p.parametros().containsKey("origem")) {
            filtro.append(" AND o.id = :origem");
        }
        return filtro.toString();
    }

    private String filtroOrigemAtendimento(Periodo p) {
        if (!p.parametros().containsKey("tipo") && !p.parametros().containsKey("origem")) {
            return "";
        }
        StringBuilder filtro = new StringBuilder("""
                 AND EXISTS (
                    SELECT 1 FROM formularios f JOIN origens_formulario o ON o.id = f.origem_id
                    WHERE f.atendimento_id = a.id
                """);
        if (p.parametros().containsKey("tipo")) {
            filtro.append(" AND o.tipo = :tipo");
        }
        if (p.parametros().containsKey("origem")) {
            filtro.append(" AND o.id = :origem");
        }
        return filtro.append(")").toString();
    }

    private Periodo periodo(LocalDate inicio, LocalDate fim, TipoOrigemFormulario tipo, UUID origem) {
        fim = fim == null ? LocalDate.now(FUSO) : fim;
        inicio = inicio == null ? fim.minusDays(29) : inicio;
        if (fim.isBefore(inicio) || ChronoUnit.DAYS.between(inicio, fim) > 366) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Período inválido (máximo 367 dias inclusivos).");
        }
        Map<String, Object> parametros = new HashMap<>();
        parametros.put("inicio", inicio.atStartOfDay(FUSO).toOffsetDateTime());
        parametros.put("fim", fim.plusDays(1).atStartOfDay(FUSO).toOffsetDateTime());
        if (tipo != null) parametros.put("tipo", tipo.name());
        if (origem != null) parametros.put("origem", origem);
        return new Periodo(inicio, fim, parametros);
    }

    private record Periodo(LocalDate inicio, LocalDate fim, Map<String, Object> parametros) {
    }
}
