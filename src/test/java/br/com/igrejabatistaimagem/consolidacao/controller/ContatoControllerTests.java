package br.com.igrejabatistaimagem.consolidacao.controller;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.util.List;
import java.util.UUID;
import javax.sql.DataSource;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.postgresql.PostgreSQLContainer;
import br.com.igrejabatistaimagem.config.PostgreSqlTesteConfig;

@SpringBootTest(properties={"seguranca.admin.email=admin.fixture@example.test", "seguranca.admin.senha=Senha-Fixture-123!", "integracoes.whatsapp.phone-number-id="})
@AutoConfigureMockMvc(addFilters = false)
@Import(PostgreSqlTesteConfig.class)
class ContatoControllerTests {
    private static final String BASE = "/api/v1/contatos";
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
        }
        origem = jdbc.sql("SELECT id FROM origens_formulario WHERE ativa AND tipo='CULTO' ORDER BY ordem LIMIT 1").query(UUID.class).single();
        admin = jdbc.sql("SELECT id FROM usuarios WHERE perfil='ADMIN'").query(UUID.class).single();
    }

    @Test
    void cadastroExclusivoPorFormularioDeveNormalizarEPreservarCamposPermitidos() throws Exception {
        mvc.perform(post(BASE).contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isMethodNotAllowed());
        UUID id = cadastrar("  Ana Teste  ", "(11) 96123-4567");
        mvc.perform(get(BASE + "/{id}", id)).andExpect(status().isOk())
                .andExpect(jsonPath("$.nome").value("Ana Teste"))
                .andExpect(jsonPath("$.telefone").value("+5511961234567"))
                .andExpect(jsonPath("$.autorizacaoContato").value(true))
                .andExpect(jsonPath("$.origemCadastro").value("FORMULARIO"))
                .andExpect(jsonPath("$.idade").doesNotExist()).andExpect(jsonPath("$.bairro").doesNotExist())
                .andExpect(jsonPath("$.criadoEm").isNotEmpty()).andExpect(jsonPath("$.atualizadoEm").isNotEmpty());
        mvc.perform(get(BASE + "/por-telefone").param("telefone", "(11) 96123-4567"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.id").value(id.toString()));
    }

    @Test
    void pesquisaDeveCombinarNomeParcialSemDiferenciarCaixaETelefonePaginado() throws Exception {
        cadastrar("Ana Teste", "(11) 96123-4567");
        cadastrar("Bruno Teste", "(11) 96234-5678");
        mvc.perform(get(BASE).param("nome", "aNA").param("telefone", "(96123)").param("size", "1").param("sort", "nome,asc"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.page.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].nome").value("Ana Teste"));
        mvc.perform(get(BASE).param("nome", "%")).andExpect(status().isOk())
                .andExpect(jsonPath("$.page.totalElements").value(0));
        mvc.perform(get(BASE).param("sort", "campoInexistente,asc")).andExpect(status().isBadRequest());
        mvc.perform(get(BASE).param("telefone", "abc")).andExpect(status().isBadRequest());
    }

    @Test
    void atualizacaoDeveAuditarPreservarAutorizacaoERecusarDuplicidade() throws Exception {
        UUID ana = cadastrar("Ana", "(11) 96123-4567");
        cadastrar("Bruno", "(11) 96234-5678");
        mvc.perform(put(BASE + "/{id}", ana).principal(() -> admin.toString()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"nome\":\"Ana Atualizada\",\"telefone\":\"(11) 96345-6789\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.autorizacaoContato").value(true))
                .andExpect(jsonPath("$.telefone").value("+5511963456789"));
        assertThat(jdbc.sql("SELECT responsavel_id FROM historico_correcao_contato WHERE contato_id=:id")
                .param("id", ana).query(UUID.class).single()).isEqualTo(admin);
        assertThat(jdbc.sql("SELECT dados_novos::text FROM historico_correcao_contato WHERE contato_id=:id")
                .param("id", ana).query(String.class).single()).doesNotContain("idade", "bairro");
        mvc.perform(put(BASE + "/{id}", ana).principal(() -> admin.toString()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"nome\":\"Ana\",\"telefone\":\"(11) 96234-5678\"}")).andExpect(status().isConflict());
        mvc.perform(get(BASE + "/{id}", ana)).andExpect(jsonPath("$.telefone").value("+5511963456789"));
    }

    @Test
    void atualizacaoDeveValidarNomeTelefoneEAutorizacaoExplicita() throws Exception {
        UUID id = cadastrar("Ana", "(11) 96123-4567");
        mvc.perform(put(BASE + "/{id}", id).principal(() -> admin.toString()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"nome\":\" \",\"telefone\":\"\"}")).andExpect(status().isBadRequest());
        mvc.perform(put(BASE + "/{id}", id).principal(() -> admin.toString()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"nome\":\"Ana\",\"telefone\":\"123\"}")).andExpect(status().isBadRequest());
        mvc.perform(put(BASE + "/{id}", id).principal(() -> admin.toString()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"nome\":\"Ana\",\"telefone\":\"(11) 96123-4567\",\"autorizacaoContato\":false}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.autorizacaoContato").value(false));
    }

    @Test
    void consultasNaoDevemIniciarAtendimentoEDevemPreservarHistorico() throws Exception {
        UUID id = cadastrar("Ana", "(11) 96123-4567");
        mvc.perform(get(BASE + "/{id}/atendimentos", id)).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].status").value("AGUARDANDO_CONTATO"))
                .andExpect(jsonPath("$[0].formularios.length()").value(1));
        mvc.perform(get(BASE + "/{id}/primeiro-disparo/tentativas", id)).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
        mvc.perform(get(BASE + "/{id}", UUID.randomUUID())).andExpect(status().isNotFound());
        mvc.perform(get(BASE + "/por-telefone")).andExpect(status().isBadRequest());
    }

    private UUID cadastrar(String nome, String telefone) throws Exception {
        String response = mvc.perform(post("/api/v1/formularios").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"nome":"%s","telefone":"%s","origemId":"%s","tipoDecisao":"CONVERSAO"}
                        """.formatted(nome, telefone, origem))).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(response, "$.id");
        String detail = mvc.perform(get("/api/v1/formularios/{id}", id)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return UUID.fromString(JsonPath.read(detail, "$.contatoId"));
    }
}
