package br.com.igrejabatistaimagem.consolidacao.controller;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.util.List;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.postgresql.PostgreSQLContainer;
import br.com.igrejabatistaimagem.config.PostgreSqlTesteConfig;

@SpringBootTest(properties={"seguranca.admin.email=admin.fixture@example.test", "seguranca.admin.senha=Senha-Fixture-123!", "integracoes.whatsapp.phone-number-id="})
@AutoConfigureMockMvc(addFilters = false)
@Import(PostgreSqlTesteConfig.class)
class RelatorioControllerTests {
    @Autowired private MockMvc mvc;
    @Autowired private JdbcClient jdbc;
    @Autowired private DataSource fonteDeDados;
    @Autowired private PostgreSQLContainer postgres;
    private UUID culto;
    private UUID gi;

    @BeforeEach
    void preparar() throws Exception {
        try (var c = fonteDeDados.getConnection(); var statement = c.createStatement()) {
            assertThat(c.getMetaData().getURL()).isEqualTo(postgres.getJdbcUrl());
            for (String table : List.of("eventos_whatsapp", "historico_correcao_formulario",
                    "historico_correcao_contato", "tentativas_primeiro_disparo", "formularios", "atendimentos",
                    "contatos")) statement.executeUpdate("DELETE FROM " + table);
        }
        culto = jdbc.sql("SELECT id FROM origens_formulario WHERE ativa AND tipo='CULTO' ORDER BY ordem LIMIT 1").query(UUID.class).single();
        gi = UUID.randomUUID();
        jdbc.sql("INSERT INTO origens_formulario (id,nome,tipo,ordem) VALUES (:id,:nome,'GI',10000)")
                .param("id", gi).param("nome", "GI fixture " + gi).update();
    }

    @Test
    void pessoasDevemSerDistintasEUsarDataOriginalMesmoComImportacaoRecente() throws Exception {
        UUID nova = contato("Nova", "+5511961234567", "2026-10-10T15:00:00Z");
        UUID antiga = contato("Antiga", "+5511962345678", "2026-09-01T15:00:00Z");
        UUID a = atendimento(nova, "2026-10-10T15:00:00Z");
        UUID b = atendimento(antiga, "2026-09-01T15:00:00Z");
        formulario(nova, a, culto, "2026-10-10T15:00:00Z", "CONVERSAO", "FORMULARIO");
        formulario(nova, a, culto, "2026-10-10T16:00:00Z", "CONVERSAO", "FORMULARIO");
        formulario(nova, a, culto, "2026-10-10T17:00:00Z", "RECONCILIACAO", "IMPORTACAO");
        formulario(antiga, b, culto, "2026-09-01T15:00:00Z", "CONVERSAO", "LEGADO");
        formulario(antiga, b, gi, "2026-10-10T18:00:00Z", "CONVERSAO", "FORMULARIO");
        relatorio("pessoas").andExpect(status().isOk()).andExpect(jsonPath("$.pessoasUnicas").value(2))
                .andExpect(jsonPath("$.pessoasNovas").value(1)).andExpect(jsonPath("$.pessoasRecorrentes").value(1))
                .andExpect(jsonPath("$.conversoes").value(2)).andExpect(jsonPath("$.reconciliacoes").value(1))
                .andExpect(jsonPath("$.balcaoConexao").doesNotExist());
        relatorio("formularios").andExpect(status().isOk()).andExpect(jsonPath("$.recebidos").value(4))
                .andExpect(jsonPath("$.online").value(3)).andExpect(jsonPath("$.importados").value(1))
                .andExpect(jsonPath("$.vinculados").value(4)).andExpect(jsonPath("$.pendentes").value(0));
        mvc.perform(get("/api/v1/relatorios/pessoas").param("inicio", "2026-10-10").param("fim", "2026-10-10")
                .param("tipo", "GI").param("origemId", gi.toString())).andExpect(status().isOk())
                .andExpect(jsonPath("$.pessoasUnicas").value(1)).andExpect(jsonPath("$.pessoasRecorrentes").value(1));
    }

    @Test
    void formularioRecenteNaoDeveIncluirAtendimentoAntigoDaMesmaPessoa() throws Exception {
        UUID pessoa = contato("Pessoa", "+5511961234567", "2026-09-01T15:00:00Z");
        UUID antigo = atendimento(pessoa, "2026-09-01T15:00:00Z");
        formulario(pessoa, antigo, gi, "2026-09-01T15:00:00Z", "CONVERSAO", "FORMULARIO");
        jdbc.sql("UPDATE atendimentos SET status='ENCERRADO', encerrado_em='2026-09-02T15:00:00Z' WHERE id=:id")
                .param("id", antigo).update();
        UUID atual = atendimento(pessoa, "2026-10-10T15:00:00Z");
        formulario(pessoa, atual, culto, "2026-10-10T15:00:00Z", "CONVERSAO", "FORMULARIO");
        relatorio("atendimentos").andExpect(status().isOk()).andExpect(jsonPath("$.criadosNoPeriodo").value(1))
                .andExpect(jsonPath("$.porStatusAtual.length()").value(1))
                .andExpect(jsonPath("$.porStatusAtual[0].chave").value("AGUARDANDO_CONTATO"))
                .andExpect(jsonPath("$.eventosNoPeriodo.encerramentos").value(0));
    }

    @Test
    void eventosDevemUsarPropriaDataESessaoSemDependerDaDataDeCriacao() throws Exception {
        UUID pessoa = contato("Pessoa", "+5511961234567", "2026-09-01T15:00:00Z");
        UUID a = atendimento(pessoa, "2026-09-01T15:00:00Z");
        formulario(pessoa, a, gi, "2026-09-01T15:00:00Z", "CONVERSAO", "FORMULARIO");
        UUID reserva = UUID.randomUUID();
        jdbc.sql("""
                UPDATE atendimentos SET status='CONCLUIDO', encerrado_em='2026-10-11T15:00:00Z',
                    status_primeiro_envio='LIDO', reserva_id=:reserva, meta_message_id='relatorio-saida',
                    aceito_em='2026-10-10T15:00:00Z', primeiro_envio_em='2026-10-10T15:00:01Z',
                    primeira_entrega_em='2026-10-10T15:00:02Z', primeira_leitura_em='2026-10-10T15:00:03Z',
                    primeira_resposta_em='2026-10-10T15:00:04Z' WHERE id=:id
                """).param("id", a).param("reserva", reserva).update();
        for (String tipo : List.of("ENVIADO", "ENTREGUE", "LIDO", "RESPONDIDO")) {
            jdbc.sql("""
                    INSERT INTO eventos_whatsapp (id,meta_message_id,tipo,ocorrido_em,processado_em,atendimento_id)
                    VALUES (:id,:mensagem,:tipo,'2026-10-10T15:00:04Z','2026-10-10T15:00:05Z',:atendimento)
                    """).param("id", UUID.randomUUID()).param("mensagem", "relatorio-" + tipo)
                    .param("tipo", tipo).param("atendimento", a).update();
        }
        jdbc.sql("""
                INSERT INTO tentativas_primeiro_disparo (contato_id,atendimento_id,reserva_id,status,falhou_em)
                VALUES (:contato,:atendimento,:reserva,'LIDO','2026-10-10T14:00:00Z')
                """).param("contato", pessoa).param("atendimento", a).param("reserva", reserva).update();
        // Sessão distinta: início manual no período, sem disparo automático.
        UUID pessoaManual = contato("Pessoa manual", "+5511963456789", "2026-09-01T15:00:00Z");
        UUID manual = atendimento(pessoaManual, "2026-09-01T15:00:00Z");
        formulario(pessoaManual, manual, gi, "2026-09-01T15:00:00Z", "CONVERSAO", "FORMULARIO");
        UUID responsavel = jdbc.sql("SELECT id FROM usuarios WHERE perfil='ADMIN' LIMIT 1")
                .query(UUID.class).single();
        jdbc.sql("""
                UPDATE contatos SET autorizacao_contato=true,
                    primeiro_disparo_reservado_em='2026-10-10T14:30:00Z' WHERE id=:id
                """).param("id", pessoaManual).update();
        jdbc.sql("""
                UPDATE atendimentos SET status='EM_ATENDIMENTO', iniciado_manualmente=true,
                    iniciado_manualmente_em='2026-10-10T14:30:00Z',
                    iniciado_manualmente_por=:responsavel,
                    iniciado_manualmente_motivo='Inicio manual para teste de relatorio'
                WHERE id=:id
                """).param("id", manual).param("responsavel", responsavel).update();
        relatorio("atendimentos").andExpect(status().isOk()).andExpect(jsonPath("$.criadosNoPeriodo").value(0))
                .andExpect(jsonPath("$.porStatusAtual.length()").value(0))
                .andExpect(jsonPath("$.eventosNoPeriodo.envios").value(1))
                .andExpect(jsonPath("$.eventosNoPeriodo.entregas").value(1))
                .andExpect(jsonPath("$.eventosNoPeriodo.leituras").value(1))
                .andExpect(jsonPath("$.eventosNoPeriodo.respostas").value(1))
                .andExpect(jsonPath("$.eventosNoPeriodo.falhas").value(1))
                .andExpect(jsonPath("$.eventosNoPeriodo.iniciosManuais").value(1))
                .andExpect(jsonPath("$.eventosNoPeriodo.conclusoes").value(0));
        mvc.perform(get("/api/v1/relatorios/atendimentos").param("inicio", "2026-10-10").param("fim", "2026-10-10")
                .param("tipo", "CULTO")).andExpect(status().isOk()).andExpect(jsonPath("$.eventosNoPeriodo.envios").value(0));
    }

    @Test
    void relatoriosDevemValidarPeriodoERecusarResumoAntigo() throws Exception {
        for (String endpoint : List.of("pessoas", "formularios", "atendimentos")) {
            mvc.perform(get("/api/v1/relatorios/" + endpoint).param("inicio", "2026-10-11").param("fim", "2026-10-10"))
                    .andExpect(status().isBadRequest());
            mvc.perform(get("/api/v1/relatorios/" + endpoint).param("inicio", "2024-01-01").param("fim", "2026-10-10"))
                    .andExpect(status().isBadRequest());
        }
        mvc.perform(get("/api/v1/relatorios/resumo")).andExpect(status().isNotFound());
    }

    private ResultActions relatorio(String endpoint) throws Exception {
        return mvc.perform(get("/api/v1/relatorios/" + endpoint).param("inicio", "2026-10-10").param("fim", "2026-10-10"));
    }

    private UUID contato(String nome, String telefone, String data) {
        UUID id = UUID.randomUUID();
        jdbc.sql("INSERT INTO contatos (id,nome,telefone,criado_em,origem_cadastro) VALUES (:id,:nome,:telefone,CAST(:data AS timestamptz),'FORMULARIO')")
                .param("id", id).param("nome", nome).param("telefone", telefone).param("data", data).update();
        return id;
    }

    private UUID atendimento(UUID contato, String data) {
        UUID id = UUID.randomUUID();
        jdbc.sql("INSERT INTO atendimentos (id,contato_id,criado_em) VALUES (:id,:contato,CAST(:data AS timestamptz))")
                .param("id", id).param("contato", contato).param("data", data).update();
        return id;
    }

    private void formulario(UUID contato, UUID atendimento, UUID origem, String data, String decisao, String entrada) {
        jdbc.sql("""
                INSERT INTO formularios (id,dados_originais,contato_id,atendimento_id,origem_id,status_triagem,data_original,tipo_decisao,origem_registro)
                VALUES (:id,'{}',:contato,:atendimento,:origem,'VINCULADO',CAST(:data AS timestamptz),:decisao,:entrada)
                """).param("id", UUID.randomUUID()).param("contato", contato).param("atendimento", atendimento).param("origem", origem)
                .param("data", data).param("decisao", decisao).param("entrada", entrada).update();
    }
}
