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

import br.com.igrejabatistaimagem.consolidacao.dto.response.ResumoRelatorioResponse;
import br.com.igrejabatistaimagem.consolidacao.dto.response.ResumoRelatorioResponse.Contagem;
import br.com.igrejabatistaimagem.consolidacao.dto.response.ResumoRelatorioResponse.OrigemContagem;
import br.com.igrejabatistaimagem.consolidacao.enums.TipoOrigemFormulario;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class RelatorioService {

    private static final ZoneId FUSO = ZoneId.of("America/Sao_Paulo");

    private static final String FILTRO = """
            FROM formularios f LEFT JOIN origens_formulario o ON o.id = f.origem_id
            WHERE f.importado_em >= :inicio AND f.importado_em < :fim
              AND (CAST(:tipo AS text) IS NULL OR o.tipo = CAST(:tipo AS text))
              AND (CAST(:origem AS uuid) IS NULL OR f.origem_id = CAST(:origem AS uuid))
            """;

    private static final String DECISOES = """
            SELECT coalesce(f.tipo_decisao, 'NAO_INFORMADO') AS chave, count(*) AS total
            %s
            GROUP BY chave
            ORDER BY chave
            """.formatted(FILTRO);

    private static final String COORTE_ATENDIMENTOS = """
            FROM atendimentos a
            WHERE a.contato_id IN (SELECT f.contato_id %s)
            """.formatted(FILTRO);

    private static final String COORTE_TENTATIVAS = """
            FROM tentativas_primeiro_disparo t
            WHERE t.contato_id IN (SELECT DISTINCT f.contato_id %s AND f.contato_id IS NOT NULL)
            """.formatted(FILTRO);

    private static final String MARCOS_MENSAGENS = """
            SELECT count(*) FILTER (WHERE a.primeiro_envio_em IS NOT NULL
                        OR a.primeira_entrega_em IS NOT NULL OR a.primeira_leitura_em IS NOT NULL) AS envio,
                   count(*) FILTER (WHERE a.primeira_entrega_em IS NOT NULL
                        OR a.primeira_leitura_em IS NOT NULL) AS entrega,
                   count(*) FILTER (WHERE a.primeira_leitura_em IS NOT NULL) AS leitura,
                   count(*) FILTER (WHERE a.primeira_resposta_em IS NOT NULL) AS resposta
            """;

    private final JdbcClient jdbc;

    public ResumoRelatorioResponse consultar(LocalDate inicio, LocalDate fim, TipoOrigemFormulario tipo, UUID origem) {
        fim = fim == null ? LocalDate.now(FUSO) : fim;
        inicio = inicio == null ? fim.minusDays(29) : inicio;
        if (fim.isBefore(inicio) || ChronoUnit.DAYS.between(inicio, fim) > 366) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Período inválido (máximo 367 dias inclusivos).");
        }

        Map<String, Object> parametros = new HashMap<>();
        parametros.put("inicio", inicio.atStartOfDay(FUSO).toOffsetDateTime());
        parametros.put("fim", fim.plusDays(1).atStartOfDay(FUSO).toOffsetDateTime());
        parametros.put("tipo", tipo == null ? null : tipo.name());
        parametros.put("origem", origem);

        long formularios = jdbc.sql("SELECT count(*) " + FILTRO).params(parametros).query(Long.class).single();
        long contatos = jdbc.sql("SELECT count(DISTINCT f.contato_id) " + FILTRO)
                .params(parametros).query(Long.class).single();
        var recorrencia = jdbc.sql("""
                WITH contatos_no_periodo AS (
                    SELECT f.contato_id, bool_or(f.recorrente) AS recorrente
                    %s
                      AND f.contato_id IS NOT NULL
                    GROUP BY f.contato_id
                )
                SELECT count(*) FILTER (WHERE recorrente = FALSE) AS novos,
                       count(*) FILTER (WHERE recorrente = TRUE) AS recorrentes,
                       (SELECT count(*) FROM formularios f
                        LEFT JOIN origens_formulario o ON o.id = f.origem_id
                        WHERE f.importado_em >= :inicio AND f.importado_em < :fim
                          AND (CAST(:tipo AS text) IS NULL OR o.tipo = CAST(:tipo AS text))
                          AND (CAST(:origem AS uuid) IS NULL OR f.origem_id = CAST(:origem AS uuid))
                          AND f.status_triagem <> 'VINCULADO') AS pendencias
                FROM contatos_no_periodo
                """.formatted(FILTRO))
                .params(parametros)
                .query((rs, n) -> new Recorrencia(rs.getLong("novos"), rs.getLong("recorrentes"), rs.getLong("pendencias")))
                .single();
        var decisoes = contar(DECISOES, parametros);
        var origens = jdbc.sql("""
                SELECT o.id, o.nome, o.tipo, count(*) AS total
                """ + FILTRO + "GROUP BY o.id, o.nome, o.tipo ORDER BY total DESC, o.nome")
                .params(parametros)
                .query((rs, n) -> new OrigemContagem(rs.getObject("id", UUID.class), rs.getString("nome"),
                        rs.getString("tipo"), rs.getLong("total")))
                .list();
        var status = contar("SELECT a.status AS chave, count(*) AS total " + COORTE_ATENDIMENTOS
                + "GROUP BY a.status ORDER BY a.status", parametros);
        var envios = contar("SELECT t.status AS chave, count(*) AS total " + COORTE_TENTATIVAS
                + "GROUP BY t.status ORDER BY t.status", parametros);
        long atendimentosManuais = jdbc.sql("""
                SELECT count(*) FROM atendimentos a
                WHERE a.iniciado_manualmente
                  AND a.contato_id IN (SELECT DISTINCT f.contato_id %s AND f.contato_id IS NOT NULL)
                """.formatted(FILTRO)).params(parametros).query(Long.class).single();
        var tentativas = jdbc.sql("""
                SELECT count(*) FILTER (WHERE t.status = 'FALHA') AS falhas,
                       count(*) FILTER (WHERE t.posicao > 1) AS novas_tentativas
                FROM (
                    SELECT t.status, row_number() OVER (PARTITION BY t.contato_id ORDER BY t.iniciado_em, t.id) AS posicao
                    """ + COORTE_TENTATIVAS + """
                ) t
                """).params(parametros)
                .query((rs, n) -> new TotaisTentativas(rs.getLong("falhas"), rs.getLong("novas_tentativas")))
                .single();
        var marcos = jdbc.sql(MARCOS_MENSAGENS + COORTE_ATENDIMENTOS)
                .params(parametros)
                .query((rs, n) -> new MarcosMensagens(rs.getLong("envio"), rs.getLong("entrega"),
                        rs.getLong("leitura"), rs.getLong("resposta")))
                .single();

        return new ResumoRelatorioResponse(inicio, fim, formularios, contatos, decisoes, origens, status, envios,
                marcos.resposta(), marcos.envio(), marcos.entrega(), marcos.leitura(),
                recorrencia.novos(), recorrencia.recorrentes(), recorrencia.pendencias(),
                atendimentosManuais, tentativas.falhas(), tentativas.novasTentativas());
    }

    private List<Contagem> contar(String consulta, Map<String, Object> parametros) {
        return jdbc.sql(consulta).params(parametros)
                .query((rs, n) -> new Contagem(rs.getString("chave"), rs.getLong("total")))
                .list();
    }

    private record MarcosMensagens(long envio, long entrega, long leitura, long resposta) {}
    private record Recorrencia(long novos, long recorrentes, long pendencias) {}
    private record TotaisTentativas(long falhas, long novasTentativas) {}
}
