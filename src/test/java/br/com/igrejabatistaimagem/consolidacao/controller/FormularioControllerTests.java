package br.com.igrejabatistaimagem.consolidacao.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import javax.sql.DataSource;

import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.jayway.jsonpath.JsonPath;

import br.com.igrejabatistaimagem.config.PostgreSqlTesteConfig;
import br.com.igrejabatistaimagem.consolidacao.repository.ContatoRepository;
import br.com.igrejabatistaimagem.consolidacao.repository.FormularioRepository;

@SpringBootTest(properties={"seguranca.admin.email=admin.fixture@example.test", "seguranca.admin.senha=Senha-Fixture-123!", "integracoes.whatsapp.phone-number-id="})
@AutoConfigureMockMvc(addFilters = false)
@Import(PostgreSqlTesteConfig.class)
class FormularioControllerTests {

    private static final String FORMULARIOS = "/api/v1/formularios";
    private static final String ORIGENS = FORMULARIOS + "/origens";
    private static final String XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

    private final List<UUID> origensCriadas = new ArrayList<>();
    private boolean restricoesLegadoRelaxadas;

    @Autowired
    private MockMvc mvc;

    @Autowired
    private FormularioRepository formularios;

    @Autowired
    private ContatoRepository contatos;

    @Autowired
    private DataSource fonteDeDados;

    @Autowired
    private PostgreSQLContainer postgres;

    private UUID origemPadrao;
    private UUID responsavelId;

    @BeforeEach
    void prepararBancoDeTeste() throws Exception {
        limparBancoDeTeste();
        try (var conexao = fonteDeDados.getConnection();
             var comando = conexao.createStatement();
             var admins = comando.executeQuery("SELECT id FROM usuarios WHERE perfil = 'ADMIN' ORDER BY criado_em LIMIT 1")) {
            assertThat(admins.next()).isTrue();
            responsavelId = admins.getObject(1, UUID.class);
        }
        origemPadrao = cadastrarOrigem("Origem padrão de teste", 10000);
    }

    @AfterEach
    void limparAposTeste() throws Exception {
        limparBancoDeTeste();
        if (restricoesLegadoRelaxadas) {
            restaurarRestricoesDeOrigem();
        }
        if (!origensCriadas.isEmpty()) {
            try (var conexao = fonteDeDados.getConnection();
                 var comando = conexao.prepareStatement("DELETE FROM origens_formulario WHERE id = ?")) {
                for (UUID id : origensCriadas) {
                    comando.setObject(1, id);
                    comando.addBatch();
                }
                comando.executeBatch();
            }
        }
    }

    @Test
    void deveListarOrigensAtivasEInativasEPermitirReativacao() throws Exception {
        UUID ativa = cadastrarOrigemPelaApi("Origem ativa teste", "EVENTO");
        UUID inativa = cadastrarOrigemPelaApi("Origem inativa teste", "EVENTO");
        mvc.perform(patch(ORIGENS + "/{id}/ativa", inativa)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"ativa\":false}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.ativa").value(false));

        mvc.perform(get(ORIGENS + "/administracao"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[?(@.id == '%s')].ativa".formatted(ativa), contains(true)))
            .andExpect(jsonPath("$[?(@.id == '%s')].ativa".formatted(inativa), contains(false)));

        mvc.perform(patch(ORIGENS + "/{id}/ativa", inativa)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"ativa\":true}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.ativa").value(true));
        mvc.perform(get(ORIGENS))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[?(@.id == '%s')].ativa".formatted(inativa), contains(true)));
        mvc.perform(patch(ORIGENS + "/{id}/ativa", UUID.randomUUID())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"ativa\":true}"))
            .andExpect(status().isNotFound());
    }

    @Test
    void deveListarECorrigirFormularioLegadoSemOrigem() throws Exception {
        habilitarFormularioLegado();
        UUID legado = inserirFormularioLegado();

        var lista = mvc.perform(get(FORMULARIOS + "/sem-origem").param("page", "0").param("size", "10"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.page.totalElements").value(1))
            .andExpect(jsonPath("$.content[0].id").value(legado.toString()))
            .andReturn();
        assertThat((Object) JsonPath.read(lista.getResponse().getContentAsString(), "$.content[0].origemId"))
            .isNull();
        String importadoEm = JsonPath.read(lista.getResponse().getContentAsString(), "$.content[0].importadoEm");

        var corrigido = mvc.perform(patch(FORMULARIOS + "/{id}/origem", legado)
                .principal(() -> responsavelId.toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"origemId\":\"%s\"}".formatted(origemPadrao)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.origemId").value(origemPadrao.toString()))
            .andExpect(jsonPath("$.dadosOriginais.Nome").value("Pessoa legada"))
            .andExpect(jsonPath("$.statusTriagem").value("PENDENTE"))
            .andReturn();
        assertThat(JsonPath.<String>read(corrigido.getResponse().getContentAsString(), "$.importadoEm"))
            .isEqualTo(importadoEm);
        assertThat((Object) JsonPath.read(corrigido.getResponse().getContentAsString(), "$.contatoId")).isNull();
        assertThat(contatos.count()).isZero();
        assertThat(formularios.count()).isEqualTo(1);

        try (var conexao = fonteDeDados.getConnection();
             var atendimentos = conexao.createStatement();
             var consulta = conexao.prepareStatement("""
                     SELECT dados_anteriores, dados_novos, responsavel_id, alterado_em
                     FROM historico_correcao_formulario WHERE formulario_id = ?
                     """)) {
            try (var contagem = atendimentos.executeQuery("SELECT count(*) FROM atendimentos")) {
                assertThat(contagem.next()).isTrue();
                assertThat(contagem.getLong(1)).isZero();
            }
            consulta.setObject(1, legado);
            try (var resultado = consulta.executeQuery()) {
                assertThat(resultado.next()).isTrue();
                assertThat(JsonPath.<String>read(resultado.getString("dados_anteriores"), "$.origemId"))
                    .isEqualTo("null");
                assertThat(JsonPath.<String>read(resultado.getString("dados_novos"), "$.origemId"))
                    .isEqualTo(origemPadrao.toString());
                assertThat(resultado.getObject("responsavel_id", UUID.class)).isEqualTo(responsavelId);
                assertThat(resultado.getTimestamp("alterado_em")).isNotNull();
                assertThat(resultado.next()).isFalse();
            }
        }

        mvc.perform(get(FORMULARIOS + "/sem-origem"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.page.totalElements").value(0));
    }

    @Test
    void deveRespeitarLimiteMaximoDoPeriodoDoRelatorio() throws Exception {
        mvc.perform(get("/api/v1/relatorios/resumo")
                .param("inicio", "2025-01-01")
                .param("fim", "2026-01-02"))
            .andExpect(status().isOk());

        mvc.perform(get("/api/v1/relatorios/resumo")
                .param("inicio", "2025-01-01")
                .param("fim", "2026-01-03"))
            .andExpect(status().isBadRequest());
    }

    @Test
    void deveRejeitarCorrecaoDeOrigemInvalidaRepetidaOuFormularioInexistente() throws Exception {
        habilitarFormularioLegado();
        UUID legado = inserirFormularioLegado();
        UUID origemInativa = cadastrarOrigemPelaApi("Origem inativa para legado", "EVENTO");
        mvc.perform(patch(ORIGENS + "/{id}/ativa", origemInativa)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"ativa\":false}"))
            .andExpect(status().isOk());

        mvc.perform(patch(FORMULARIOS + "/{id}/origem", legado)
                .principal(() -> responsavelId.toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"origemId\":\"%s\"}".formatted(origemInativa)))
            .andExpect(status().isBadRequest());
        mvc.perform(patch(FORMULARIOS + "/{id}/origem", legado)
                .principal(() -> responsavelId.toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"origemId\":\"%s\"}".formatted(UUID.randomUUID())))
            .andExpect(status().isBadRequest());

        mvc.perform(patch(FORMULARIOS + "/{id}/origem", legado)
                .principal(() -> responsavelId.toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"origemId\":\"%s\"}".formatted(origemPadrao)))
            .andExpect(status().isOk());
        mvc.perform(patch(FORMULARIOS + "/{id}/origem", legado)
                .principal(() -> responsavelId.toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"origemId\":\"%s\"}".formatted(origemPadrao)))
            .andExpect(status().isConflict());
        mvc.perform(patch(FORMULARIOS + "/{id}/origem", UUID.randomUUID())
                .principal(() -> responsavelId.toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"origemId\":\"%s\"}".formatted(origemPadrao)))
            .andExpect(status().isNotFound());
    }

    @Test
    void deveListarAsOpcoesDeCultoNaOrdemCadastrada() throws Exception {
        UUID segunda = cadastrarOrigem("Culto de teste da manhã", 20);
        UUID primeira = cadastrarOrigem("Culto de teste da noite", 10);

        var resultado = mvc.perform(get(ORIGENS))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[?(@.id == '%s')].nome".formatted(primeira), contains("Culto de teste da noite")))
            .andExpect(jsonPath("$[?(@.id == '%s')].nome".formatted(segunda), contains("Culto de teste da manhã")))
            .andExpect(jsonPath("$[?(@.id == '%s')].tipo".formatted(primeira), contains("CULTO")))
            .andReturn();

        List<String> ids = JsonPath.read(resultado.getResponse().getContentAsString(), "$[*].id");
        assertThat(ids).containsSubsequence(primeira.toString(), segunda.toString());
    }

    @Test
    void deveCadastrarTiposDeOrigemEConsultarPorTipoOuId() throws Exception {
        UUID culto = cadastrarOrigemPelaApi("Encontro de teste", "CULTO");
        UUID gi = cadastrarOrigemPelaApi("  Encontro de teste  ", "GI");
        UUID evento = cadastrarOrigemPelaApi("Encontro de teste", "EVENTO");

        mvc.perform(get(ORIGENS + "/{id}", gi))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.id").value(gi.toString()))
            .andExpect(jsonPath("$.nome").value("Encontro de teste"))
            .andExpect(jsonPath("$.tipo").value("GI"));

        var resultado = mvc.perform(get(ORIGENS).param("tipo", "GI"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[?(@.id == '%s')].nome".formatted(gi), contains("Encontro de teste")))
            .andReturn();

        List<String> ids = JsonPath.read(resultado.getResponse().getContentAsString(), "$[*].id");
        assertThat(ids).contains(gi.toString()).doesNotContain(culto.toString(), evento.toString());
    }

    @Test
    void deveRejeitarNomeVazioTipoInvalidoOuOrigemRepetidaNaMesmaCategoria() throws Exception {
        enviarOrigem("""
                {"nome": " ", "tipo": "GI"}
                """).andExpect(status().isBadRequest());
        enviarOrigem("""
                {"nome": "Sem tipo"}
                """).andExpect(status().isBadRequest());
        enviarOrigem("""
                {"nome": "Tipo inválido", "tipo": "OUTRO"}
                """).andExpect(status().isBadRequest());

        cadastrarOrigemPelaApi("Evento de teste repetido", "EVENTO");
        enviarOrigem("""
                {"nome": "  Evento de teste repetido  ", "tipo": "EVENTO"}
                """).andExpect(status().isConflict());
    }

    @Test
    void deveManterOrigemPorRespostaMesmoQuandoContatoJaExiste() throws Exception {
        UUID gi = cadastrarOrigemPelaApi("GI de teste", "GI");
        UUID evento = cadastrarOrigemPelaApi("Evento de teste", "EVENTO");
        String dados = """
                {"nome": "Ana Teste", "telefone": "(11) 96123-4567", "origemId": "%s",
                 "tipoDecisao":"CONVERSAO"}
                """;

        var respostaGi = enviarFormulario(dados.formatted(gi))
            .andExpect(status().isCreated())
            .andReturn();
        URI localizacaoGi = URI.create(respostaGi.getResponse().getHeader(HttpHeaders.LOCATION));

        var respostaEvento = enviarFormulario(dados.formatted(evento))
            .andExpect(status().isCreated())
            .andReturn();
        URI localizacaoEvento = URI.create(respostaEvento.getResponse().getHeader(HttpHeaders.LOCATION));

        var giConsultado = mvc.perform(get(localizacaoGi))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.origemId").value(gi.toString()))
            .andExpect(jsonPath("$.dadosOriginais.Origem").value("GI de teste"))
            .andExpect(jsonPath("$.dadosOriginais['Tipo de origem']").value("GI"))
            .andExpect(jsonPath("$.statusTriagem").value("VINCULADO"))
            .andReturn();
        String contatoId = JsonPath.read(giConsultado.getResponse().getContentAsString(), "$.contatoId");
        mvc.perform(get(localizacaoEvento))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.origemId").value(evento.toString()))
            .andExpect(jsonPath("$.statusTriagem").value("VINCULADO"))
            .andExpect(jsonPath("$.contatoId").value(contatoId))
            .andExpect(jsonPath("$.dadosOriginais.Origem").value("Evento de teste"))
            .andExpect(jsonPath("$.dadosOriginais['Tipo de origem']").value("EVENTO"));

        assertThat(contatos.count()).isEqualTo(1);
    }

    @Test
    void deveSalvarFormularioProprioComCultoEDecisaoEVincularAoContato() throws Exception {
        UUID origem = cadastrarOrigem("Culto de teste", 10);

        var resultado = enviarFormulario("""
                {"nome": "  Ana Teste  ", "telefone": "(11) 96123-4567",
                 "origemId": "%s", "tipoDecisao": "RECONCILIACAO"}
                """.formatted(origem))
            .andExpect(status().isCreated())
            .andExpect(header().exists(HttpHeaders.LOCATION))
            .andExpect(jsonPath("$.id").isString())
            .andReturn();

        var contato = contatos.findByTelefone("+5511961234567").orElseThrow();
        assertThat(contato.getNome()).isEqualTo("Ana Teste");
        assertThat(contato.isAutorizacaoContato()).isTrue();
        URI localizacao = URI.create(resultado.getResponse().getHeader(HttpHeaders.LOCATION));
        assertThat(localizacao.getPath()).matches(FORMULARIOS + "/[0-9a-f-]{36}");

        mvc.perform(get(localizacao))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.statusTriagem").value("VINCULADO"))
            .andExpect(jsonPath("$.origemId").value(origem.toString()))
            .andExpect(jsonPath("$.contatoId").value(contato.getId().toString()))
            .andExpect(jsonPath("$.dadosOriginais['Qual culto']").value("Culto de teste"))
            .andExpect(jsonPath("$.dadosOriginais.Origem").value("Culto de teste"))
            .andExpect(jsonPath("$.dadosOriginais['Tipo de origem']").value("CULTO"))
            .andExpect(jsonPath("$.dadosOriginais.Nome").value("  Ana Teste  "))
            .andExpect(jsonPath("$.dadosOriginais.Telefone").value("(11) 96123-4567"))
            .andExpect(jsonPath("$.dadosOriginais['Conversão ou Reconciliação']").value("Reconciliação"))
            .andExpect(jsonPath("$.dadosOriginais['Autorização para contato']").value("Sim"))
            .andExpect(jsonPath("$.autorizacaoContato").value(true));
    }

    @Test
    void deveRegistrarNovaAutorizacaoEmFormularioRecorrenteSemDuplicarContato() throws Exception {
        var primeiro = enviarFormulario("""
                {"nome":"Ana Teste","telefone":"(11) 96123-4567",
                 "origemId":"%s","tipoDecisao":"CONVERSAO"}
                """.formatted(origemPadrao))
                .andExpect(status().isCreated())
                .andReturn();
        String primeiroId = JsonPath.<String>read(primeiro.getResponse().getContentAsString(), "$.id");
        var primeiroConsultado = mvc.perform(get(FORMULARIOS + "/{id}", primeiroId))
                .andExpect(status().isOk())
                .andReturn();
        String contatoId = JsonPath.<String>read(
                primeiroConsultado.getResponse().getContentAsString(), "$.contatoId");

        var contato = contatos.findById(UUID.fromString(contatoId)).orElseThrow();
        contato.alterarAutorizacaoContato(false);
        contatos.saveAndFlush(contato);

        var recorrente = enviarFormulario("""
                {"nome":"Ana Teste","telefone":"(11) 96123-4567",
                 "origemId":"%s","tipoDecisao":"RECONCILIACAO"}
                """.formatted(origemPadrao))
                .andExpect(status().isCreated())
                .andReturn();

        String recorrenteId = JsonPath.<String>read(recorrente.getResponse().getContentAsString(), "$.id");
        mvc.perform(get(FORMULARIOS + "/{id}", recorrenteId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.recorrente").value(true))
                .andExpect(jsonPath("$.autorizacaoContato").value(true))
                .andExpect(jsonPath("$.contatoId").value(contatoId));
        assertThat(contatos.count()).isEqualTo(1);
        assertThat(contatos.findById(UUID.fromString(contatoId)).orElseThrow().isAutorizacaoContato()).isTrue();
    }

    @Test
    void deveExigirOrigemEPreservarFormularioComTelefoneEmUso() throws Exception {
        enviarFormulario("""
                {"nome": "Ana Teste", "telefone": "(11) 96123-4567"}
                """).andExpect(status().isBadRequest());
        enviarFormulario("""
                {"nome": "Ana Teste", "telefone": "(11) 96123-4567", "origemId":"%s", "tipoDecisao":"CONVERSAO"}
                """.formatted(origemPadrao))
            .andExpect(status().isCreated());

        var resposta = enviarFormulario("""
                {"nome": "Bruno Teste", "telefone": "+55 11 96123-4567", "origemId":"%s", "tipoDecisao":"CONVERSAO"}
                """.formatted(origemPadrao))
            .andExpect(status().isCreated())
            .andReturn();
        URI localizacao = URI.create(resposta.getResponse().getHeader(HttpHeaders.LOCATION));

        mvc.perform(get(localizacao))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.statusTriagem").value("TELEFONE_EM_USO"))
            .andExpect(jsonPath("$.contatoId").doesNotExist());

        assertThat(contatos.count()).isEqualTo(1);
        assertThat(formularios.count()).isEqualTo(2);
    }

    @Test
    void deveRejeitarDadosInvalidosNoFormularioProprioAntesDeSalvar() throws Exception {
        enviarFormulario("""
                {"nome": " ", "telefone": ""}
                """)
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.erros.nome").exists())
            .andExpect(jsonPath("$.erros.telefone").exists());
        enviarFormulario("""
                {"nome": "Ana Teste", "telefone": "(11) 96123-4567", "origemId":"%s"}
                """.formatted(origemPadrao)).andExpect(status().isBadRequest());
        enviarFormulario("""
                {"nome": "Ana Teste", "telefone": "123", "origemId":"%s"}
                """.formatted(origemPadrao)).andExpect(status().isBadRequest());
        enviarFormulario("""
                {"nome": "Ana Teste", "telefone": "(11) 96123-4567", "origemId": "%s"}
                """.formatted(UUID.randomUUID())).andExpect(status().isBadRequest());
        enviarFormulario("""
                {"nome": "Ana Teste", "telefone": "(11) 96123-4567", "tipoDecisao": "OUTRA"}
                """).andExpect(status().isBadRequest());

        assertThat(formularios.count()).isZero();
        assertThat(contatos.count()).isZero();
    }

    @Test
    void deveCorrigirEReprocessarFormularioSemReimportarOuDuplicarContato() throws Exception {
        importar(planilha(new String[]{"Nome", "Telefone", "Conversão ou Reconciliação"},
                new String[]{"Ana Teste", "123", "Conversão"}))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resultados.NUMERO_INCORRETO").value(1));
        var lista = mvc.perform(get(FORMULARIOS).param("status", "NUMERO_INCORRETO"))
                .andExpect(status().isOk())
                .andReturn();
        String id = JsonPath.read(lista.getResponse().getContentAsString(), "$.content[0].id");

        mvc.perform(patch(FORMULARIOS + "/{id}/corrigir", id)
                .principal(() -> responsavelId.toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"nome":"Ana Teste","telefone":"(11) 96123-4567","origemId":"%s",
                     "tipoDecisao":"CONVERSAO","autorizacaoContato":true}
                    """.formatted(origemPadrao)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statusTriagem").value("VINCULADO"))
                .andExpect(jsonPath("$.dadosOriginais.Telefone").value("123"))
                .andExpect(jsonPath("$.dadosCorrigidos.Telefone").value("(11) 96123-4567"));

        mvc.perform(post(FORMULARIOS + "/{id}/reprocessar", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statusTriagem").value("VINCULADO"));
        assertThat(contatos.count()).isEqualTo(1);
        assertThat(formularios.count()).isEqualTo(1);
    }

    @Test
    void deveImportarManterValoresOriginaisETriarContatos() throws Exception {
        cadastrarOrigem("Domingo à noite", 10);
        cadastrarOrigem("Domingo de manhã", 11);
        var cabecalhos = new String[]{
                "Qual culto", "Nome", "Telefone", "Idade", "Qual o gênero", "Bairro",
                "Conversão ou Reconciliação", "Autorização para contato"
        };

        importar(planilha(cabecalhos,
                new String[]{"Domingo à noite", "Ana Teste", "(11) 96123-4567", "27", "Feminino", "Centro", "Conversão", "Sim"},
                new String[]{null, "ANA TESTE", "+55 11 96123-4567", null, null, null, "Reconciliação"},
                new String[]{"Domingo de manhã", "Bruno Teste", "(11) 96123-4567", "32", "Masculino", "Centro", "Reconciliação"},
                new String[]{null, "Pessoa sem telefone"},
                new String[]{null, "Pessoa com telefone errado", "123"},
                new String[]{null, "Carla Teste", "(11) 96234-5678", null, null, null, "Conversão"}))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.recebidos").value(6))
            .andExpect(jsonPath("$.importados").value(6))
            .andExpect(jsonPath("$.jaImportados").value(0))
            .andExpect(jsonPath("$.resultados.VINCULADO").value(3))
            .andExpect(jsonPath("$.resultados.TELEFONE_EM_USO").value(1))
            .andExpect(jsonPath("$.resultados.DADOS_INSUFICIENTES").value(1))
            .andExpect(jsonPath("$.resultados.NUMERO_INCORRETO").value(1));

        var ana = contatos.findByTelefone("+5511961234567").orElseThrow();
        assertThat(contatos.count()).isEqualTo(2);
        assertThat(ana.getNome()).isEqualTo("Ana Teste");
        assertThat(ana.getIdade()).isEqualTo((short) 27);
        assertThat(ana.getBairro()).isEqualTo("Centro");
        assertThat(ana.isAutorizacaoContato()).isTrue();

        mvc.perform(get(FORMULARIOS).param("status", "VINCULADO"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.page.totalElements").value(3))
            .andExpect(jsonPath("$.content[?(@.dadosOriginais.Nome == 'ANA TESTE')].contatoId",
                    contains(ana.getId().toString())));

        var lista = mvc.perform(get(FORMULARIOS).param("status", "TELEFONE_EM_USO"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.page.totalElements").value(1))
            .andReturn();
        String id = JsonPath.read(lista.getResponse().getContentAsString(), "$.content[0].id");

        mvc.perform(get(FORMULARIOS + "/{id}", id))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.dadosOriginais['Qual culto']").value("Domingo de manhã"))
            .andExpect(jsonPath("$.dadosOriginais.Nome").value("Bruno Teste"))
            .andExpect(jsonPath("$.dadosOriginais.Telefone").value("(11) 96123-4567"))
            .andExpect(jsonPath("$.dadosOriginais.Idade").value("32"))
            .andExpect(jsonPath("$.dadosOriginais['Qual o gênero']").value("Masculino"))
            .andExpect(jsonPath("$.dadosOriginais.Bairro").value("Centro"))
            .andExpect(jsonPath("$.dadosOriginais['Conversão ou Reconciliação']").value("Reconciliação"))
            .andExpect(jsonPath("$.statusTriagem").value("TELEFONE_EM_USO"))
            .andExpect(jsonPath("$.contatoId").doesNotExist());
    }

    @Test
    void deveImportarCabecalhosDoFormularioAtualComConferenciaComoCulto() throws Exception {
        String[] titulos = {"Submission Date", "Qual Culto?", "Nome e Sobrenome", "Telefone (WhatsApp)",
                "Qual a Idade do Visitante?", "Qual o bairro do Visitante?", "É Novo Convertido ou Reconciliação?",
                "Qual seu Gênero?", "Submission ID"};
        String[] resposta = {"1/12/2026", "Conferência", "Ana Teste", "(11) 96123-4567",
                "28", "Centro", "Novo Convertido", "Feminino", "origem-do-formulario-atual"};

        byte[] excel = planilha(titulos, resposta);
        mvc.perform(multipart(FORMULARIOS + "/importacoes")
                .file(new MockMultipartFile("arquivo", "respostas.xlsx", XLSX, excel)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.importados").value(1))
                .andExpect(jsonPath("$.resultados.VINCULADO").value(1));

        resposta[5] = "Bairro alterado na exportação";
        mvc.perform(multipart(FORMULARIOS + "/importacoes")
                .file(new MockMultipartFile("arquivo", "respostas.xlsx", XLSX, planilha(titulos, resposta))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.jaImportados").value(1));

        var contato = contatos.findByTelefone("+5511961234567").orElseThrow();
        assertThat(contato.getIdade()).isEqualTo((short) 28);
        assertThat(contato.getBairro()).isEqualTo("Centro");
        mvc.perform(get(FORMULARIOS))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].dadosOriginais['Qual Culto?']").value("Conferência"))
                .andExpect(jsonPath("$.content[0].dadosOriginais['Submission ID']").value("origem-do-formulario-atual"));

        mvc.perform(get("/api/v1/relatorios/resumo").param("tipo", "CULTO"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.decisoes[0].chave").value("CONVERSAO"))
                .andExpect(jsonPath("$.decisoes[0].total").value(1))
                .andExpect(jsonPath("$.origens[0].nome").value("Conferência"))
                .andExpect(jsonPath("$.origens[0].tipo").value("CULTO"));
    }

    @Test
    void deveRejeitarImportacaoInteiraQuandoPlanilhaTemOrigemInvalida() throws Exception {
        byte[] excel = planilha(new String[]{"Qual Culto?", "Nome e Sobrenome", "Telefone (WhatsApp)"},
                new String[]{"Conferência", "Ana Teste", "(11) 96123-4567"},
                new String[]{"Culto não cadastrado", "Bruno Teste", "(11) 96234-5678"});

        importar(excel).andExpect(status().isBadRequest());

        assertThat(formularios.count()).isZero();
        assertThat(contatos.count()).isZero();
    }

    @Test
    void deveSepararDecisoesPorFormularioSemDuplicarContatosNoPeriodoEOrigem() throws Exception {
        String formulario = """
                {"nome":"Ana Teste","telefone":"(11) 96123-4567","origemId":"%s", "tipoDecisao":%s}
                """;
        UUID evento = cadastrarOrigemPelaApi("Evento fora do filtro", "EVENTO");
        var ids = new ArrayList<UUID>();
        for (String decisao : List.of("\"CONVERSAO\"", "\"RECONCILIACAO\"", "\"CONVERSAO\"")) {
            var resposta = enviarFormulario(formulario.formatted(origemPadrao, decisao))
                    .andExpect(status().isCreated()).andReturn();
            ids.add(UUID.fromString(JsonPath.read(resposta.getResponse().getContentAsString(), "$.id")));
        }
        enviarFormulario(formulario.formatted(evento, "\"CONVERSAO\"")).andExpect(status().isCreated());
        var contato = contatos.findByTelefone("+5511961234567").orElseThrow();

        try (var conexao = fonteDeDados.getConnection();
             var datas = conexao.prepareStatement("UPDATE formularios SET importado_em = CAST(? AS timestamptz) WHERE id = ?");
             var marcos = conexao.prepareStatement("""
                     UPDATE atendimentos SET reserva_id = ?, meta_message_id = 'wamid.relatorio-teste',
                         status_primeiro_envio = 'LIDO', status = 'EM_ATENDIMENTO',
                         aceito_em = '2026-10-16T12:00:00-03:00',
                         primeira_leitura_em = '2026-10-16T12:02:00-03:00',
                         primeira_resposta_em = '2026-10-16T12:03:00-03:00'
                     WHERE contato_id = ?
                     """)) {
            String[] datasFixture = {"2026-10-16T00:00:00-03:00", "2026-10-17T23:58:00-03:00",
                    "2026-10-17T23:59:59-03:00"};
            for (int i = 0; i < ids.size(); i++) {
                datas.setString(1, datasFixture[i]);
                datas.setObject(2, ids.get(i));
                datas.executeUpdate();
            }
            marcos.setObject(1, UUID.randomUUID());
            marcos.setObject(2, contato.getId());
            marcos.executeUpdate();
        }
        try (var conexao = fonteDeDados.getConnection();
             var primeira = conexao.prepareStatement("""
                     INSERT INTO tentativas_primeiro_disparo
                         (contato_id, atendimento_id, reserva_id, status, iniciado_em, concluido_em,
                          codigo_falha, descricao_falha_original, descricao_falha_simplificada,
                          categoria_falha, falhou_em)
                     SELECT contato_id, id, ?, 'FALHA',
                            TIMESTAMPTZ '2026-10-16T11:59:00-03:00',
                            TIMESTAMPTZ '2026-10-16T12:00:00-03:00',
                            '130429', 'Limite de taxa', 'O limite de taxa foi atingido.',
                            'INTEGRACAO', TIMESTAMPTZ '2026-10-16T12:00:00-03:00'
                     FROM atendimentos WHERE contato_id = ?
                     """);
             var segunda = conexao.prepareStatement("""
                     INSERT INTO tentativas_primeiro_disparo
                         (contato_id, atendimento_id, reserva_id, meta_message_id, status, iniciado_em, concluido_em)
                     SELECT contato_id, id, ?, 'wamid.relatorio-retry', 'LIDO',
                            TIMESTAMPTZ '2026-10-16T12:01:00-03:00',
                            TIMESTAMPTZ '2026-10-16T12:02:00-03:00'
                     FROM atendimentos WHERE contato_id = ?
                     """)) {
            primeira.setObject(1, UUID.randomUUID());
            primeira.setObject(2, contato.getId());
            assertThat(primeira.executeUpdate()).isEqualTo(1);
            segunda.setObject(1, UUID.randomUUID());
            segunda.setObject(2, contato.getId());
            assertThat(segunda.executeUpdate()).isEqualTo(1);
        }

        mvc.perform(get("/api/v1/relatorios/resumo").param("inicio", "2026-10-16").param("fim", "2026-10-17")
                        .param("tipo", "CULTO").param("origemId", origemPadrao.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.formularios").value(3))
                .andExpect(jsonPath("$.contatosUnicos").value(1))
                .andExpect(jsonPath("$.falhasPrimeiroDisparo").value(1))
                .andExpect(jsonPath("$.novasTentativasPrimeiroDisparo").value(1))
                .andExpect(jsonPath("$.contatosNovos").value(0))
                .andExpect(jsonPath("$.contatosRecorrentes").value(1))
                .andExpect(jsonPath("$.decisoes.length()").value(2))
                .andExpect(jsonPath("$.decisoes[0].chave").value("CONVERSAO"))
                .andExpect(jsonPath("$.decisoes[0].total").value(2))
                .andExpect(jsonPath("$.decisoes[1].chave").value("RECONCILIACAO"))
                .andExpect(jsonPath("$.decisoes[1].total").value(1))
                .andExpect(jsonPath("$.origens[0].total").value(3))
                .andExpect(jsonPath("$.atendimentosPorStatus[0].chave").value("EM_ATENDIMENTO"))
                .andExpect(jsonPath("$.atendimentosPorStatus[0].total").value(1))
                .andExpect(jsonPath("$.primeiroEnvioPorStatus[0].chave").value("FALHA"))
                .andExpect(jsonPath("$.primeiroEnvioPorStatus[0].total").value(1))
                .andExpect(jsonPath("$.primeiroEnvioPorStatus[1].chave").value("LIDO"))
                .andExpect(jsonPath("$.primeiroEnvioPorStatus[1].total").value(1))
                .andExpect(jsonPath("$.atendimentosComEnvio").value(1))
                .andExpect(jsonPath("$.atendimentosComEntrega").value(1))
                .andExpect(jsonPath("$.atendimentosComLeitura").value(1))
                .andExpect(jsonPath("$.atendimentosComResposta").value(1));

        mvc.perform(get("/api/v1/relatorios/resumo").param("inicio", "2026-10-18").param("fim", "2026-10-18")
                        .param("origemId", origemPadrao.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.formularios").value(0))
                .andExpect(jsonPath("$.atendimentosComEnvio").value(0));

        mvc.perform(get("/api/v1/relatorios/resumo").param("inicio", "2026-10-18").param("fim", "2026-10-17"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void deveImportarSomenteOsIdsNovosAoReceberPlanilhaAtualizada() throws Exception {
        var cabecalhos = new String[]{"ID da resposta", "Nome", "Telefone", "Bairro"};
        var antiga = new String[]{"1", "Ana Teste", "(11) 96123-4567", "Centro"};
        importar(planilha(cabecalhos, antiga)).andExpect(status().isOk());

        importar(planilha(cabecalhos,
                new String[]{"1", "Ana Teste", "(11) 96123-4567", "Bairro alterado na planilha"},
                new String[]{"2", "Bruno Teste", "(11) 96234-5678"}))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.recebidos").value(2))
            .andExpect(jsonPath("$.importados").value(1))
            .andExpect(jsonPath("$.jaImportados").value(1));

        mvc.perform(get(FORMULARIOS))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.page.totalElements").value(2))
            .andExpect(jsonPath("$.content[?(@.dadosOriginais.Nome == 'Ana Teste')].dadosOriginais.Bairro",
                    contains("Centro")));
    }

    @Test
    void devePreservarRespostasIguaisSemIdEIgnorarAReimportacao() throws Exception {
        var cabecalhos = new String[]{"Nome", "Telefone", "Conversão ou Reconciliação"};
        var resposta = new String[]{"Ana Teste", "(11) 96123-4567", "Conversão"};
        byte[] arquivo = planilha(cabecalhos, resposta, resposta);

        importar(arquivo)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.importados").value(2));
        importar(arquivo)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.importados").value(0))
            .andExpect(jsonPath("$.jaImportados").value(2));
        importar(planilha(cabecalhos, resposta, resposta, resposta))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.importados").value(1))
            .andExpect(jsonPath("$.jaImportados").value(2));

        assertThat(formularios.count()).isEqualTo(3);
        assertThat(contatos.count()).isEqualTo(1);
    }

    @Test
    void deveRejeitarArquivoInvalidoEResponder404ParaFormularioInexistente() throws Exception {
        importar(new byte[]{1, 2, 3}).andExpect(status().isBadRequest());
        mvc.perform(get(FORMULARIOS + "/{id}", UUID.randomUUID())).andExpect(status().isNotFound());
        assertThat(formularios.count()).isZero();
    }

    private void limparBancoDeTeste() throws Exception {
        try (var conexao = fonteDeDados.getConnection()) {
            assertThat(conexao.getMetaData().getURL()).isEqualTo(postgres.getJdbcUrl());
            try (var comando = conexao.createStatement()) {
                comando.executeUpdate("DELETE FROM historico_correcao_formulario");
                comando.executeUpdate("DELETE FROM historico_correcao_contato");
                comando.executeUpdate("DELETE FROM tentativas_primeiro_disparo");
                comando.executeUpdate("DELETE FROM formularios");
                comando.executeUpdate("DELETE FROM atendimentos");
                comando.executeUpdate("DELETE FROM contatos");
            }
        }
    }

    private void habilitarFormularioLegado() throws SQLException {
        try (var conexao = fonteDeDados.getConnection();
             var comando = conexao.createStatement()) {
            assertThat(conexao.getMetaData().getURL()).isEqualTo(postgres.getJdbcUrl());
            comando.execute("ALTER TABLE formularios DROP CONSTRAINT IF EXISTS ck_formularios_origem_obrigatoria");
            comando.execute("ALTER TABLE formularios ALTER COLUMN origem_id DROP NOT NULL");
            restricoesLegadoRelaxadas = true;
        }
    }

    private UUID inserirFormularioLegado() throws SQLException {
        UUID id = UUID.randomUUID();
        try (var conexao = fonteDeDados.getConnection();
             var comando = conexao.prepareStatement("""
                     INSERT INTO formularios (id, dados_originais, status_triagem, importado_em, origem_id)
                     VALUES (?, CAST(? AS jsonb), 'PENDENTE', CURRENT_TIMESTAMP, NULL)
                     """)) {
            comando.setObject(1, id);
            comando.setString(2, "{\"Nome\":\"Pessoa legada\"}");
            comando.executeUpdate();
        }
        return id;
    }

    private void restaurarRestricoesDeOrigem() throws SQLException {
        try (var conexao = fonteDeDados.getConnection();
             var comando = conexao.createStatement()) {
            comando.execute("""
                    ALTER TABLE formularios ADD CONSTRAINT ck_formularios_origem_obrigatoria
                    CHECK (origem_id IS NOT NULL) NOT VALID
                    """);
            comando.execute("ALTER TABLE formularios VALIDATE CONSTRAINT ck_formularios_origem_obrigatoria");
            comando.execute("ALTER TABLE formularios ALTER COLUMN origem_id SET NOT NULL");
            restricoesLegadoRelaxadas = false;
        }
    }

    private UUID cadastrarOrigem(String nome, int ordem) throws SQLException {
        UUID id = UUID.randomUUID();
        try (var conexao = fonteDeDados.getConnection();
             var comando = conexao.prepareStatement("INSERT INTO origens_formulario (id, nome, ordem) VALUES (?, ?, ?)")) {
            comando.setObject(1, id);
            comando.setString(2, nome);
            comando.setInt(3, ordem);
            comando.executeUpdate();
        }
        origensCriadas.add(id);
        return id;
    }

    private UUID cadastrarOrigemPelaApi(String nome, String tipo) throws Exception {
        var resultado = enviarOrigem("""
                {"nome": "%s", "tipo": "%s"}
                """.formatted(nome, tipo))
            .andExpect(status().isCreated())
            .andReturn();

        String identificador = JsonPath.read(resultado.getResponse().getContentAsString(), "$.id");
        UUID id = UUID.fromString(identificador);
        origensCriadas.add(id);

        URI localizacao = URI.create(resultado.getResponse().getHeader(HttpHeaders.LOCATION));
        assertThat(localizacao.getPath()).isEqualTo(ORIGENS + "/" + id);
        assertThat(JsonPath.<String>read(resultado.getResponse().getContentAsString(), "$.nome")).isEqualTo(nome.strip());
        assertThat(JsonPath.<String>read(resultado.getResponse().getContentAsString(), "$.tipo")).isEqualTo(tipo);
        return id;
    }

    private ResultActions enviarOrigem(String dados) throws Exception {
        return mvc.perform(post(ORIGENS).contentType(MediaType.APPLICATION_JSON).content(dados));
    }

    private ResultActions enviarFormulario(String dados) throws Exception {
        return mvc.perform(post(FORMULARIOS).contentType(MediaType.APPLICATION_JSON).content(dados));
    }

    private ResultActions importar(byte[] dados) throws Exception {
        return mvc.perform(multipart(FORMULARIOS + "/importacoes")
                .file(new MockMultipartFile("arquivo", "respostas.xlsx", XLSX, dados)).param("origemId", origemPadrao.toString()));
    }

    private static byte[] planilha(String[] cabecalhos, String[]... respostas) throws IOException {
        try (var excel = new XSSFWorkbook(); var saida = new ByteArrayOutputStream()) {
            var aba = excel.createSheet("Respostas");
            var cabecalho = aba.createRow(0);
            for (int coluna = 0; coluna < cabecalhos.length; coluna++) {
                cabecalho.createCell(coluna).setCellValue(cabecalhos[coluna]);
            }
            for (int indice = 0; indice < respostas.length; indice++) {
                var linha = aba.createRow(indice + 1);
                for (int coluna = 0; coluna < respostas[indice].length; coluna++) {
                    String valor = respostas[indice][coluna];
                    if (valor != null) {
                        linha.createCell(coluna).setCellValue(valor);
                    }
                }
            }
            excel.write(saida);
            return saida.toByteArray();
        }
    }
}
