package br.com.igrejabatistaimagem.consolidacao.controller;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.io.ByteArrayOutputStream;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import javax.sql.DataSource;
import com.jayway.jsonpath.JsonPath;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.postgresql.PostgreSQLContainer;
import br.com.igrejabatistaimagem.config.PostgreSqlTesteConfig;

@SpringBootTest(properties={"integracoes.n8n.token=teste-integracao", "seguranca.admin.email=admin.fixture@example.test",
        "seguranca.admin.senha=Senha-Fixture-123!", "integracoes.whatsapp.phone-number-id="})
@AutoConfigureMockMvc(addFilters = false)
@Import(PostgreSqlTesteConfig.class)
class FormularioControllerTests {
    private static final String BASE = "/api/v1/formularios";
    private static final String NOME_ORIGEM = "Origem teste V1 Celebração";
    private static final String[] COLUNAS = {"Submission Date", "Qual Culto?", "Nome e Sobrenome",
            "Telefone (Whats)", "É Novo Convertido ou Renconciliação?", "Submission ID"};
    @Autowired private MockMvc mvc;
    @Autowired private DataSource fonteDeDados;
    @Autowired private PostgreSQLContainer postgres;
    @Autowired private JdbcClient jdbc;
    private UUID origem;
    private UUID admin;

    @BeforeEach
    void prepararBancoDeTeste() throws Exception {
        try (var c = fonteDeDados.getConnection(); var statement = c.createStatement()) {
            assertThat(c.getMetaData().getURL()).isEqualTo(postgres.getJdbcUrl());
            for (String table : List.of("eventos_whatsapp", "historico_correcao_formulario",
                    "historico_correcao_contato", "tentativas_primeiro_disparo", "formularios", "atendimentos",
                    "contatos")) statement.executeUpdate("DELETE FROM " + table);
            statement.executeUpdate("DELETE FROM origens_formulario WHERE nome LIKE 'Origem teste V1%'");
        }
        admin = jdbc.sql("SELECT id FROM usuarios WHERE perfil='ADMIN'").query(UUID.class).single();
        origem = criarOrigem(NOME_ORIGEM, true);
    }

    @Test
    void formularioPublicoDeveValidarOrigemDecisaoETelefoneSemExporDadosNoProtocolo() throws Exception {
        mvc.perform(post(BASE).contentType(MediaType.APPLICATION_JSON)
                .content("{\"nome\":\"Ana\",\"telefone\":\"123\"}")).andExpect(status().isBadRequest());
        mvc.perform(post(BASE).contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"nome":"Ana","telefone":"(11) 96123-4567","origemId":"%s","tipoDecisao":"BALCAO_CONEXAO"}
                        """.formatted(origem))).andExpect(status().isBadRequest());
        String protocolo = enviar("Ana", "(11) 96123-4567").andExpect(status().isCreated())
                .andExpect(jsonPath("$.dadosOriginais").doesNotExist()).andExpect(jsonPath("$.contatoId").doesNotExist())
                .andExpect(header().exists("Location")).andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(protocolo, "$.id");
        mvc.perform(get(BASE + "/{id}", id)).andExpect(status().isOk())
                .andExpect(jsonPath("$.statusTriagem").value("VINCULADO"))
                .andExpect(jsonPath("$.tipoDecisao").value("CONVERSAO"))
                .andExpect(jsonPath("$.dataOriginal").isNotEmpty())
                .andExpect(jsonPath("$.autorizacaoContato").value(true));
    }

    @Test
    void origemObrigatoriaDeveSerImpostaPeloBanco() {
        assertThatThrownBy(() -> jdbc.sql("INSERT INTO formularios (id,dados_originais) VALUES (gen_random_uuid(),'{}')").update())
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(jdbc.sql("SELECT count(*) FROM formularios").query(Long.class).single()).isZero();
    }

    @Test
    void submissoesDevemCompartilharContatoEAtendimentoESepararTelefoneEmUso() throws Exception {
        enviar("Ana", "(11) 96123-4567").andExpect(status().isCreated());
        enviar("ANA", "+55 11 96123-4567").andExpect(status().isCreated());
        String diferente = JsonPath.read(enviar("Outra pessoa", "(11) 96123-4567").andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.id");
        mvc.perform(get(BASE + "/{id}", diferente)).andExpect(jsonPath("$.statusTriagem").value("TELEFONE_EM_USO"));
        assertThat(jdbc.sql("SELECT count(*) FROM contatos").query(Long.class).single()).isEqualTo(1);
        assertThat(jdbc.sql("SELECT count(*) FROM atendimentos").query(Long.class).single()).isEqualTo(1);
    }

    @Test
    void importacaoDeveGravarPendenciasEPreservarDataOriginalSemAutorizarContato() throws Exception {
        byte[] arquivo = planilha(COLUNAS,
                linha("Ana", "(11) 96123-4567", "Conversão", "1"),
                linha("Bruno", "(11) 96234-5678", "Balcão Conexão", "2"),
                linha("Carla", "123", "Reconciliação", "3"));
        importar(arquivo).andExpect(status().isOk()).andExpect(jsonPath("$.encontrados").value(3))
                .andExpect(jsonPath("$.importados").value(3)).andExpect(jsonPath("$.pendentes").value(2))
                .andExpect(jsonPath("$.rejeitados").value(0)).andExpect(jsonPath("$.erros.length()").value(2));
        assertThat(jdbc.sql("SELECT count(*) FROM contatos WHERE autorizacao_contato").query(Long.class).single()).isZero();
        assertThat(jdbc.sql("SELECT data_original FROM formularios WHERE tipo_decisao='CONVERSAO'")
                .query((rs, n) -> rs.getTimestamp(1).toInstant()).single()).isEqualTo(Instant.parse("2026-10-10T15:34:56Z"));
        UUID contato = jdbc.sql("SELECT id FROM contatos").query(UUID.class).single();
        mvc.perform(post("/api/v1/integracoes/n8n/primeiro-disparo/reservas").header("X-Integracao-Token", "teste-integracao")
                .contentType(MediaType.APPLICATION_JSON).content("{\"contatoId\":\"%s\"}".formatted(contato)))
                .andExpect(status().isNoContent());
    }

    @Test
    void origensInvalidasDevemRejeitarApenasALinhaEPermitirReimportacao() throws Exception {
        String[] desconhecida = linha("Bruno", "(11) 96234-5678", "Conversão", "2");
        desconhecida[1] = "Origem teste V1 Desconhecida";
        String[] inativa = linha("Carla", "(11) 96345-6789", "Conversão", "3");
        inativa[1] = "Origem teste V1 Inativa";
        UUID origemInativa = criarOrigem(inativa[1], false);
        byte[] arquivo = planilha(COLUNAS, linha("Ana", "(11) 96123-4567", "Conversão", "1"), desconhecida, inativa);
        importar(arquivo).andExpect(status().isOk()).andExpect(jsonPath("$.importados").value(1))
                .andExpect(jsonPath("$.rejeitados").value(2)).andExpect(jsonPath("$.erros[0].linha").value(3));
        assertThat(jdbc.sql("SELECT count(*) FROM origens_formulario WHERE nome=:nome").param("nome", desconhecida[1])
                .query(Long.class).single()).isZero();
        criarOrigem(desconhecida[1], true);
        jdbc.sql("UPDATE origens_formulario SET ativa=true WHERE id=:id").param("id", origemInativa).update();
        importar(arquivo).andExpect(status().isOk()).andExpect(jsonPath("$.duplicados").value(1))
                .andExpect(jsonPath("$.importados").value(2)).andExpect(jsonPath("$.rejeitados").value(0));
    }

    @Test
    void importacaoDevePreservarIdentificadorTextualEIgnorarTodasAsDemaisColunas() throws Exception {
        String id = "000123456789012345678901234567890";
        String[] headers = {"Submission Date", "Qual Culto?", "Nome e Sobrenome", "Telefone (Whats)",
                "É Novo Convertido ou Renconciliação?", "Submission ID", "Idade", "Bairro", "Gênero", "CPF", "Autorização para contato"};
        String[] values = {"2026-10-10T12:34:56-03:00", "  origem TESTE v1 celebracao  ", "Ana", "(11) 96123-4567",
                "Conversão", id, "25", "Centro", "X", "dado ignorado", "Sim"};
        byte[] arquivo = planilha(headers, values, values);
        importar(arquivo).andExpect(status().isOk()).andExpect(jsonPath("$.importados").value(1))
                .andExpect(jsonPath("$.duplicados").value(1));
        importar(arquivo).andExpect(status().isOk()).andExpect(jsonPath("$.importados").value(0))
                .andExpect(jsonPath("$.duplicados").value(2));
        String raw = jdbc.sql("SELECT dados_originais::text FROM formularios").query(String.class).single();
        assertThat(raw).contains(id).doesNotContain("Idade", "Bairro", "Gênero", "CPF", "Autorização", "dado ignorado");
        assertThat(jdbc.sql("SELECT autorizacao_contato FROM formularios").query(Boolean.class).single()).isFalse();
    }

    @Test
    void dataInvalidaNaoDeveSerSubstituidaPelaDataDaImportacao() throws Exception {
        String[] values = linha("Ana", "(11) 96123-4567", "Conversão", "1");
        values[0] = "data inválida";
        importar(planilha(COLUNAS, values)).andExpect(status().isOk())
                .andExpect(jsonPath("$.rejeitados").value(1))
                .andExpect(jsonPath("$.erros[0].codigo").value("DATA_ORIGINAL_INVALIDA"));
        assertThat(jdbc.sql("SELECT count(*) FROM formularios").query(Long.class).single()).isZero();
    }

    @Test
    void pendenciaDevePermitirCorrecaoAuditadaEReprocessamentoSemDuplicar() throws Exception {
        importar(planilha(COLUNAS, linha("Ana", "123", "Conversão", "1"))).andExpect(status().isOk());
        UUID id = jdbc.sql("SELECT id FROM formularios").query(UUID.class).single();
        mvc.perform(patch(BASE + "/{id}/corrigir", id).principal(() -> admin.toString()).contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"nome":"Ana","telefone":"(11) 96123-4567","origemId":"%s","tipoDecisao":"CONVERSAO"}
                        """.formatted(origem))).andExpect(status().isOk())
                .andExpect(jsonPath("$.statusTriagem").value("VINCULADO"))
                .andExpect(jsonPath("$.autorizacaoContato").value(false));
        mvc.perform(post(BASE + "/{id}/reprocessar", id)).andExpect(status().isOk());
        assertThat(jdbc.sql("SELECT count(*) FROM contatos").query(Long.class).single()).isEqualTo(1);
        assertThat(jdbc.sql("SELECT count(*) FROM historico_correcao_formulario WHERE responsavel_id=:id")
                .param("id", admin).query(Long.class).single()).isEqualTo(1);
    }

    @Test
    void alteracoesDeOrigemDevemSerAuditadasSemAlterarTipoOuVinculos() throws Exception {
        enviar("Ana", "(11) 96123-4567").andExpect(status().isCreated());
        mvc.perform(patch(BASE + "/origens/{id}/nome", origem).principal(() -> admin.toString())
                .contentType(MediaType.APPLICATION_JSON).content("{\"nome\":\"Origem teste V1 Renomeada\",\"tipo\":\"GI\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.tipo").value("CULTO"));
        mvc.perform(patch(BASE + "/origens/{id}/ativa", origem).principal(() -> admin.toString())
                .contentType(MediaType.APPLICATION_JSON).content("{\"ativa\":false}")).andExpect(status().isOk());
        enviar("Outra", "(11) 96234-5678").andExpect(status().isBadRequest());
        assertThat(jdbc.sql("SELECT origem_id FROM formularios").query(UUID.class).single()).isEqualTo(origem);
        mvc.perform(patch(BASE + "/origens/{id}/nome", origem).principal(() -> admin.toString())
                .contentType(MediaType.APPLICATION_JSON).content("{\"nome\":\"Social\"}")).andExpect(status().isConflict());
    }

    @Test
    void cadastroDeOrigemELeituraDoCatalogoDevemPreservarUnicidade() throws Exception {
        String body = "{\"nome\":\"Origem teste V1 API\",\"tipo\":\"EVENTO\"}";
        mvc.perform(post(BASE + "/origens").principal(() -> admin.toString()).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated());
        mvc.perform(post(BASE + "/origens").principal(() -> admin.toString()).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isConflict());
        mvc.perform(get(BASE + "/origens").param("tipo", "CULTO")).andExpect(status().isOk());
        assertThat(jdbc.sql("SELECT count(*) FROM origens_formulario WHERE tipo='CULTO' AND nome='Social'")
                .query(Long.class).single()).isEqualTo(1);
    }

    @Test
    void rotasLegadasEPlanilhaInvalidaDevemSerRecusadas() throws Exception {
        mvc.perform(get(BASE + "/sem-origem")).andExpect(status().is4xxClientError());
        mvc.perform(patch(BASE + "/{id}/origem", UUID.randomUUID()).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isNotFound());
        importar(new byte[]{1,2,3}).andExpect(status().isBadRequest());
    }

    private UUID criarOrigem(String nome, boolean ativa) {
        UUID id = UUID.randomUUID();
        jdbc.sql("INSERT INTO origens_formulario (id,nome,tipo,ordem,ativa) VALUES (:id,:nome,'CULTO',10000,:ativa)")
                .param("id", id).param("nome", nome).param("ativa", ativa).update();
        return id;
    }

    private ResultActions enviar(String nome, String telefone) throws Exception {
        return mvc.perform(post(BASE).contentType(MediaType.APPLICATION_JSON).content("""
                {"nome":"%s","telefone":"%s","origemId":"%s","tipoDecisao":"CONVERSAO"}
                """.formatted(nome, telefone, origem)));
    }

    private ResultActions importar(byte[] bytes) throws Exception {
        return mvc.perform(multipart(BASE + "/importacoes").file(new MockMultipartFile("arquivo", "teste.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", bytes)));
    }

    private String[] linha(String nome, String telefone, String decisao, String id) {
        return new String[]{"2026-10-10T12:34:56-03:00", NOME_ORIGEM, nome, telefone, decisao, id};
    }

    private byte[] planilha(String[] headers, String[]... dados) throws Exception {
        try (var workbook = new XSSFWorkbook(); var out = new ByteArrayOutputStream()) {
            var sheet = workbook.createSheet("Respostas");
            var header = sheet.createRow(0);
            for (int i=0; i<headers.length; i++) header.createCell(i).setCellValue(headers[i]);
            for (int row=0; row<dados.length; row++) {
                var line = sheet.createRow(row+1);
                for (int col=0; col<dados[row].length; col++) line.createCell(col).setCellValue(dados[row][col]);
            }
            workbook.write(out);
            return out.toByteArray();
        }
    }
}
