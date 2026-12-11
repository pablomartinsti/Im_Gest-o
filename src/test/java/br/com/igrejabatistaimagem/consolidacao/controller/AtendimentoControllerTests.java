package br.com.igrejabatistaimagem.consolidacao.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.jayway.jsonpath.JsonPath;

import br.com.igrejabatistaimagem.config.PostgreSqlTesteConfig;
import br.com.igrejabatistaimagem.consolidacao.enums.StatusPrimeiroEnvio;
import br.com.igrejabatistaimagem.consolidacao.enums.TipoEventoWhatsapp;
import br.com.igrejabatistaimagem.consolidacao.repository.EventoWhatsappRepository;
import br.com.igrejabatistaimagem.consolidacao.repository.TentativaPrimeiroDisparoRepository;

@SpringBootTest(properties={"integracoes.n8n.token=teste-integracao", "seguranca.admin.email=admin.fixture@example.test", "seguranca.admin.senha=Senha-Fixture-123!", "integracoes.whatsapp.phone-number-id="})
@AutoConfigureMockMvc(addFilters = false)
@Import(PostgreSqlTesteConfig.class)
class AtendimentoControllerTests {

    private static final String ATENDIMENTOS = "/api/v1/atendimentos";
    private static final String RESERVAS = "/api/v1/integracoes/n8n/primeiro-disparo/reservas";
    private static final String EVENTOS = "/api/v1/integracoes/n8n/whatsapp/eventos";
    private static final String CABECALHO_TOKEN = "X-Integracao-Token";
    private static final String TOKEN = "teste-integracao";
    private static final String TELEFONE = "(11) 96123-4567";
    private static final String WAMID_TESTE = "wamid.teste";
    private static final String RESULTADO_ACEITO = "{\"metaMessageId\":\"%s\"}".formatted(WAMID_TESTE);
    private static final long INICIO_EVENTOS = 1796309566L;

    @Autowired
    private MockMvc mvc;

    @Autowired
    private DataSource fonteDeDados;

    @Autowired
    private PostgreSQLContainer postgres;

    @Autowired
    private EventoWhatsappRepository eventosWhatsapp;

    @Autowired
    private TentativaPrimeiroDisparoRepository tentativas;

    private UUID responsavelId;

    @BeforeEach
    void prepararBancoDeTeste() throws Exception {
        try (var conexao = fonteDeDados.getConnection()) {
            assertThat(conexao.getMetaData().getURL()).isEqualTo(postgres.getJdbcUrl());
            try (var comando = conexao.createStatement()) {
                comando.executeUpdate("DELETE FROM eventos_whatsapp");
                comando.executeUpdate("DELETE FROM historico_correcao_formulario");
                comando.executeUpdate("DELETE FROM historico_correcao_contato");
                comando.executeUpdate("DELETE FROM tentativas_primeiro_disparo");
                comando.executeUpdate("DELETE FROM formularios");
                comando.executeUpdate("DELETE FROM atendimentos");
                comando.executeUpdate("DELETE FROM contatos");
                comando.executeUpdate("INSERT INTO origens_formulario (id,nome,tipo,ordem) VALUES ('11111111-1111-4111-8111-111111111111','Origem fixture V1','CULTO',10000) ON CONFLICT (id) DO NOTHING");
                try (var admins = comando.executeQuery("SELECT id FROM usuarios WHERE perfil = 'ADMIN' ORDER BY criado_em LIMIT 1")) {
                    assertThat(admins.next()).isTrue();
                    responsavelId = admins.getObject(1, UUID.class);
                }
            }
        }
    }

    @Test
    void deveAbrirSomenteUmAtendimentoPorContatoVinculado() throws Exception {
        String contatoId = vincularFormulario("Ana Teste", TELEFONE);
        assertThat(vincularFormulario("ANA TESTE", "+55 11 96123-4567")).isEqualTo(contatoId);
        var outroFormulario = enviarFormulario("Outro Nome", TELEFONE)
            .andExpect(status().isCreated())
            .andReturn();
        mvc.perform(get("/api/v1/formularios/{id}", lerCampo(outroFormulario, "$.id")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.recorrente").value(true))
            .andExpect(jsonPath("$.statusTriagem").value("TELEFONE_EM_USO"));

        var lista = mvc.perform(get(ATENDIMENTOS).param("status", "AGUARDANDO_CONTATO"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.page.totalElements").value(1))
            .andExpect(jsonPath("$.content[0].contatoId").value(contatoId))
            .andExpect(jsonPath("$.content[0].nome").value("Ana Teste"))
            .andExpect(jsonPath("$.content[0].telefone").value("+5511961234567"))
            .andExpect(jsonPath("$.content[0].status").value("AGUARDANDO_CONTATO"))
            .andExpect(jsonPath("$.content[0].statusPrimeiroEnvio").value("PENDENTE"))
            .andReturn();

        mvc.perform(get(ATENDIMENTOS + "/{id}", lerCampo(lista, "$.content[0].id")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.contatoId").value(contatoId));
    }

    @Test
    void devePreservarOrigemManualLegadaSemPermitirCadastroPelaApi() throws Exception {
        String contatoId;
        try (var c = fonteDeDados.getConnection(); var statement = c.prepareStatement(
                "INSERT INTO contatos (nome,telefone,origem_cadastro) VALUES ('Ana Teste','+5511961234567','MANUAL') RETURNING id")) {
            try (var rs = statement.executeQuery()) { rs.next(); contatoId = rs.getString(1); }
        }
        mvc.perform(post("/api/v1/contatos").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isMethodNotAllowed());
        assertThat(vincularFormulario("Ana Teste", TELEFONE)).isEqualTo(contatoId);
        mvc.perform(get("/api/v1/contatos/{id}", contatoId)).andExpect(status().isOk())
                .andExpect(jsonPath("$.origemCadastro").value("MANUAL"))
                .andExpect(jsonPath("$.autorizacaoContato").value(true));
        reservarContato(contatoId).andExpect(status().isNoContent());
    }

    @Test
    void deveImpedirDoisAtendimentosAtivosEmSubmissoesConcorrentes() throws Exception {
        Callable<Integer> submissao = () -> enviarFormulario("Ana Teste", TELEFONE)
                .andReturn().getResponse().getStatus();
        assertThat(executarConcorrentemente(submissao, submissao))
                .containsExactlyInAnyOrder(201, 201);

        var contato = mvc.perform(get("/api/v1/contatos/por-telefone").param("telefone", "+5511961234567"))
                .andExpect(status().isOk())
                .andReturn();
        String contatoId = lerCampo(contato, "$.id");
        try (var conexao = fonteDeDados.getConnection();
                var consulta = conexao.prepareStatement("""
                        SELECT count(*) FROM atendimentos
                        WHERE contato_id = ? AND status NOT IN ('CONCLUIDO', 'ENCERRADO')
                        """)) {
            consulta.setObject(1, UUID.fromString(contatoId));
            try (var resultado = consulta.executeQuery()) {
                assertThat(resultado.next()).isTrue();
                assertThat(resultado.getInt(1)).isEqualTo(1);
            }
        }
    }

    @Test
    void deveVincularFormularioRecorrenteAoNovoAtendimentoSemApagarHistorico() throws Exception {
        String contatoId = vincularFormulario("Ana Teste", TELEFONE);
        var primeiro = mvc.perform(get(ATENDIMENTOS).param("status", "AGUARDANDO_CONTATO"))
                .andExpect(status().isOk()).andReturn();
        String atendimentoAntigo = lerCampo(primeiro, "$.content[0].id");
        iniciarManual(atendimentoAntigo).andExpect(status().isOk());
        atualizarStatus(atendimentoAntigo, "CONCLUIDO").andExpect(status().isOk());

        var recorrente = enviarFormulario("Ana Teste", TELEFONE)
                .andExpect(status().isCreated())
                .andReturn();
        var formulario = mvc.perform(get("/api/v1/formularios/{id}", lerCampo(recorrente, "$.id")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.contatoId").value(contatoId))
                .andExpect(jsonPath("$.atendimentoAtivoId").isNotEmpty())
                .andExpect(jsonPath("$.recorrente").value(true))
                .andReturn();
        String atendimentoNovo = lerCampo(formulario, "$.atendimentoId");

        var listaHistorico = mvc.perform(get("/api/v1/contatos/{id}/atendimentos", contatoId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andReturn();
        List<String> idsAtendimentos = JsonPath.read(listaHistorico.getResponse().getContentAsString(), "$[*].id");
        List<String> statusAtendimentos = JsonPath.read(listaHistorico.getResponse().getContentAsString(), "$[*].status");
        assertThat(idsAtendimentos)
                .containsExactlyInAnyOrder(atendimentoAntigo, atendimentoNovo);
        assertThat(statusAtendimentos)
                .containsExactlyInAnyOrder("CONCLUIDO", "AGUARDANDO_CONTATO");
    }

    @Test
    void deveIniciarAtendimentoManualSemCriarEventosOuPermitirDisparoPendente() throws Exception {
        String contatoId = vincularFormulario("Ana Teste", TELEFONE);
        var atendimento = mvc.perform(get(ATENDIMENTOS).param("status", "AGUARDANDO_CONTATO"))
                .andExpect(status().isOk()).andReturn();
        String id = lerCampo(atendimento, "$.content[0].id");

        iniciarManual(id)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("EM_ATENDIMENTO"))
                .andExpect(jsonPath("$.iniciadoManualmente").value(true))
                .andExpect(jsonPath("$.iniciadoManualmentePor").value(responsavelId.toString()));

        reservarContato(contatoId).andExpect(status().isNoContent());
        assertThat(eventosWhatsapp.count()).isZero();
        atualizarStatus(id, "CONCLUIDO").andExpect(status().isOk());
        enviarFormulario("Ana Teste", TELEFONE).andExpect(status().isCreated());
        reservarContato(contatoId).andExpect(status().isNoContent());
    }

    @ParameterizedTest
    @ValueSource(strings = {"130429", "131016", "131026", "999999"})
    void deveImpedirQualquerReenvioAposFalhaConfirmadaEPreservarHistorico(String codigoFalha) throws Exception {
        String contatoId = vincularFormulario("Ana Teste", TELEFONE);
        var reserva = reservarContato(contatoId).andExpect(status().isCreated()).andReturn();
        String atendimentoId = lerCampo(reserva, "$.atendimentoId");
        devolverResultado(lerCampo(reserva, "$.reservaId"), "{\"codigoFalha\":\"%s\"}".formatted(codigoFalha))
                .andExpect(status().isNoContent());
        reservarContato(contatoId).andExpect(status().isNoContent());
        mvc.perform(post(ATENDIMENTOS + "/{id}/primeiro-disparo/nova-tentativa", atendimentoId))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/contatos/{id}/primeiro-disparo/tentativas", contatoId))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].status").value("FALHA"))
                .andExpect(jsonPath("$[0].permiteNovoDisparo").doesNotExist());
        iniciarManual(atendimentoId).andExpect(status().isOk());
        assertThat(tentativas.findAllByContatoIdOrderByIniciadoEmAsc(UUID.fromString(contatoId))).hasSize(1);
    }

    @ParameterizedTest
    @CsvSource({
            "131009,valores",
            "131021,remetente",
            "131042,pagamento",
            "134011,termos",
            "130472,experimento",
            "131047,24 horas",
            "368,restrita",
            "131031,restrita",
            "131048,restrição",
            "131049,reteve",
            "131050,optou",
            "131056,demais",
            "131005,autenticação",
            "131008,solicitação",
            "100,solicitação",
            "133010,registrado",
            "132000,variáveis",
            "132012,formato",
            "132015,pausado",
            "132016,desativado"
    })
    void deveOrientarFalhasSemLiberarReenvio(
            String codigoFalha, String trechoDoMotivo) throws Exception {
        String telefone = "(11) 96123-45" + codigoFalha.substring(codigoFalha.length() - 2);
        String contatoId = vincularFormulario("Pessoa " + codigoFalha, telefone);
        var reserva = reservarContato(contatoId).andExpect(status().isCreated()).andReturn();
        String atendimentoId = lerCampo(reserva, "$.atendimentoId");

        devolverResultado(lerCampo(reserva, "$.reservaId"),
                "{\"codigoFalha\":\"%s\",\"descricaoFalhaOriginal\":\"Detalhe original do provedor\"}"
                        .formatted(codigoFalha))
                .andExpect(status().isNoContent());

        mvc.perform(get("/api/v1/contatos/{id}/primeiro-disparo/tentativas", contatoId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].descricaoFalhaSimplificada", containsString(trechoDoMotivo)))
                .andExpect(jsonPath("$[0].orientacaoFalha").isNotEmpty())
                .andExpect(jsonPath("$[0].permiteNovoDisparo").doesNotExist())
                .andExpect(jsonPath("$[0].codigoFalha").doesNotExist())
                .andExpect(jsonPath("$[0].descricaoFalhaOriginal").doesNotExist());
        var tentativa = tentativas.findAllByContatoIdOrderByIniciadoEmAsc(UUID.fromString(contatoId)).getFirst();
        assertThat(tentativa.getCodigoFalha()).isEqualTo(codigoFalha);
        assertThat(tentativa.getDescricaoFalhaOriginal()).isEqualTo("Detalhe original do provedor");
        consultarAtendimento(atendimentoId)
                .andExpect(jsonPath("$.permiteNovoDisparo").doesNotExist())
                .andExpect(jsonPath("$.descricaoFalhaSimplificada").isNotEmpty())
                .andExpect(jsonPath("$.orientacaoFalha").isNotEmpty())
                .andExpect(jsonPath("$.codigoFalha").doesNotExist())
                .andExpect(jsonPath("$.motivoBloqueioDisparo").doesNotExist());
        mvc.perform(post(ATENDIMENTOS + "/{id}/primeiro-disparo/nova-tentativa", atendimentoId)
                .principal(() -> responsavelId.toString()))
                .andExpect(status().isNotFound());
    }

    @Test
    void deveBloquearNovaTentativaParaFalhaDeDestinatarioSemConclusaoDeElegibilidade() throws Exception {
        String contatoId = vincularFormulario("Ana Teste", TELEFONE);
        var primeira = reservarContato(contatoId).andExpect(status().isCreated()).andReturn();
        String atendimentoId = lerCampo(primeira, "$.atendimentoId");
        devolverResultado(lerCampo(primeira, "$.reservaId"),
                "{\"codigoFalha\":\"131026\",\"descricaoFalhaOriginal\":\"Falha de destinatário\"}")
                .andExpect(status().isNoContent());

        mvc.perform(get("/api/v1/contatos/{id}/primeiro-disparo/tentativas", contatoId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].descricaoFalhaSimplificada", containsString("não conseguiu entregar")))
                .andExpect(jsonPath("$[0].orientacaoFalha", containsString("não confirma")))
                .andExpect(jsonPath("$[0].permiteNovoDisparo").doesNotExist());
        consultarAtendimento(atendimentoId)
                .andExpect(jsonPath("$.permiteNovoDisparo").doesNotExist())
                .andExpect(jsonPath("$.orientacaoFalha", containsString("não confirma")));
        mvc.perform(post(ATENDIMENTOS + "/{id}/primeiro-disparo/nova-tentativa", atendimentoId)
                .principal(() -> responsavelId.toString()))
                .andExpect(status().isNotFound());
        reservarContato(contatoId).andExpect(status().isNoContent());
    }

    @Test
    void devePreservarDetalhesDeFalhaDesconhecidaEBloquearReenvioSemImpedirAtendimentoManual()
            throws Exception {
        String contatoId = vincularFormulario("Ana Teste", TELEFONE);
        var reserva = reservarContato(contatoId).andExpect(status().isCreated()).andReturn();
        String atendimentoId = lerCampo(reserva, "$.atendimentoId");
        devolverResultado(lerCampo(reserva, "$.reservaId"),
                "{\"codigoFalha\":\"999999\",\"descricaoFalhaOriginal\":\"Detalhe desconhecido do provedor\"}")
                .andExpect(status().isNoContent());

        mvc.perform(get("/api/v1/contatos/{id}/primeiro-disparo/tentativas", contatoId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].descricaoFalhaSimplificada", containsString("não classificada")))
                .andExpect(jsonPath("$[0].orientacaoFalha", containsString("confirme a causa")))
                .andExpect(jsonPath("$[0].permiteNovoDisparo").doesNotExist())
                .andExpect(jsonPath("$[0].codigoFalha").doesNotExist())
                .andExpect(jsonPath("$[0].descricaoFalhaOriginal").doesNotExist());
        var tentativa = tentativas.findAllByContatoIdOrderByIniciadoEmAsc(UUID.fromString(contatoId)).getFirst();
        assertThat(tentativa.getCodigoFalha()).isEqualTo("999999");
        assertThat(tentativa.getDescricaoFalhaOriginal()).isEqualTo("Detalhe desconhecido do provedor");
        consultarAtendimento(atendimentoId)
                .andExpect(jsonPath("$.permiteNovoDisparo").doesNotExist());
        mvc.perform(post(ATENDIMENTOS + "/{id}/primeiro-disparo/nova-tentativa", atendimentoId)
                .principal(() -> responsavelId.toString()))
                .andExpect(status().isNotFound());

        iniciarManual(atendimentoId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("EM_ATENDIMENTO"))
                .andExpect(jsonPath("$.iniciadoManualmente").value(true));
        assertThat(eventosWhatsapp.count()).isZero();
    }

    @Test
    void deveManterResultadoIncertoEmProcessamentoAteConfirmacao() throws Exception {
        String contatoId = vincularFormulario("Ana Teste", TELEFONE);
        var reserva = reservarContato(contatoId).andExpect(status().isCreated()).andReturn();
        String reservaId = lerCampo(reserva, "$.reservaId");

        devolverResultado(reservaId, "{}").andExpect(status().isBadRequest());

        var tentativa = tentativas.findAllByContatoIdOrderByIniciadoEmAsc(UUID.fromString(contatoId)).getFirst();
        assertThat(tentativa.getStatus()).isEqualTo(StatusPrimeiroEnvio.EM_ENVIO);
        assertThat(tentativa.getCodigoFalha()).isNull();
        mvc.perform(get("/api/v1/contatos/{id}/primeiro-disparo/tentativas", contatoId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].status").value("EM_ENVIO"))
                .andExpect(jsonPath("$[0].permiteNovoDisparo").doesNotExist());
        reservarContato(contatoId).andExpect(status().isNoContent());
    }

    @Test
    void deveControlarPrimeiroDisparoEAceitarRepeticaoDoMesmoResultado() throws Exception {
        String contatoId = vincularFormulario("Ana Teste", TELEFONE);

        var reserva = reservarContato(contatoId)
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.contatoId").value(contatoId))
            .andExpect(jsonPath("$.telefone").value("+5511961234567"))
            .andExpect(jsonPath("$.nome").value("Ana Teste"))
            .andReturn();
        String reservaId = lerCampo(reserva, "$.reservaId");
        String atendimentoId = lerCampo(reserva, "$.atendimentoId");

        consultarAtendimento(atendimentoId)
            .andExpect(jsonPath("$.statusPrimeiroEnvio").value("EM_ENVIO"));
        reservarContato(contatoId).andExpect(status().isNoContent());

        devolverResultado(reservaId, "{}")
            .andExpect(status().isBadRequest());
        devolverResultado(reservaId, """
                {"metaMessageId":"wamid.teste", "codigoFalha":"131026"}
                """).andExpect(status().isBadRequest());

        devolverResultado(reservaId, RESULTADO_ACEITO).andExpect(status().isNoContent());
        devolverResultado(reservaId, RESULTADO_ACEITO).andExpect(status().isNoContent());
        devolverResultado(reservaId, "{\"codigoFalha\":\"131026\"}").andExpect(status().isConflict());

        assertThat(vincularFormulario("Ana Teste", TELEFONE)).isEqualTo(contatoId);
        reservarContato(contatoId).andExpect(status().isNoContent());
        consultarAtendimento(atendimentoId)
            .andExpect(jsonPath("$.status").value("AGUARDANDO_ENTREGA"))
            .andExpect(jsonPath("$.statusPrimeiroEnvio").value("ACEITO"))
            .andExpect(jsonPath("$.aceitoEm").isNotEmpty())
            .andExpect(jsonPath("$.primeiroEnvioEm").doesNotExist());
    }

    @Test
    void deveGuardarEventoRecebidoAntesDoWamidEProcessarApenasUmaVez() throws Exception {
        String contatoId = vincularFormulario("Ana Teste", TELEFONE);
        var reserva = reservarContato(contatoId).andExpect(status().isCreated()).andReturn();
        String atendimentoId = lerCampo(reserva, "$.atendimentoId");
        String leitura = dadosEvento("read", INICIO_EVENTOS);

        receberEvento(leitura).andExpect(status().isNoContent());
        receberEvento(leitura).andExpect(status().isNoContent());
        assertThat(eventosWhatsapp.findAllByMetaMessageIdOrderByOcorridoEmAsc(WAMID_TESTE))
            .singleElement().satisfies(evento -> {
                assertThat(evento.getTipo()).isEqualTo(TipoEventoWhatsapp.LIDO);
                assertThat(evento.getOcorridoEm()).isEqualTo(Instant.ofEpochSecond(INICIO_EVENTOS));
                assertThat(evento.getProcessadoEm()).isNull();
            });
        consultarAtendimento(atendimentoId)
            .andExpect(jsonPath("$.statusPrimeiroEnvio").value("EM_ENVIO"));

        devolverResultado(lerCampo(reserva, "$.reservaId"), RESULTADO_ACEITO).andExpect(status().isNoContent());
        receberEvento(leitura).andExpect(status().isNoContent());

        consultarAtendimento(atendimentoId)
            .andExpect(jsonPath("$.status").value("AGUARDANDO_RESPOSTA"))
            .andExpect(jsonPath("$.statusPrimeiroEnvio").value("LIDO"))
            .andExpect(jsonPath("$.primeiraLeituraEm").value(Instant.ofEpochSecond(INICIO_EVENTOS).toString()))
            .andExpect(jsonPath("$.primeiraEntregaEm").doesNotExist());
        assertThat(eventosWhatsapp.findAllByMetaMessageIdOrderByOcorridoEmAsc(WAMID_TESTE))
            .singleElement().satisfies(evento -> assertThat(evento.getProcessadoEm()).isNotNull());
    }

    @Test
    void deveAtualizarHorariosSemRegredirUmaMensagemLida() throws Exception {
        String contatoId = vincularFormulario("Ana Teste", TELEFONE);
        var reserva = reservarContato(contatoId).andExpect(status().isCreated()).andReturn();
        String atendimentoId = lerCampo(reserva, "$.atendimentoId");
        devolverResultado(lerCampo(reserva, "$.reservaId"), RESULTADO_ACEITO).andExpect(status().isNoContent());

        receberEvento(dadosEvento("sent", INICIO_EVENTOS + 1)).andExpect(status().isNoContent());
        consultarAtendimento(atendimentoId)
            .andExpect(jsonPath("$.status").value("AGUARDANDO_ENTREGA"))
            .andExpect(jsonPath("$.statusPrimeiroEnvio").value("ENVIADO"))
            .andExpect(jsonPath("$.primeiroEnvioEm").value(Instant.ofEpochSecond(INICIO_EVENTOS + 1).toString()));

        receberEvento(dadosEvento("read", INICIO_EVENTOS + 3)).andExpect(status().isNoContent());
        receberEvento(dadosEvento("delivered", INICIO_EVENTOS + 2)).andExpect(status().isNoContent());
        receberEvento(dadosEvento("sent", INICIO_EVENTOS)).andExpect(status().isNoContent());
        receberEvento(dadosEvento("failed", INICIO_EVENTOS + 4)).andExpect(status().isNoContent());

        consultarAtendimento(atendimentoId)
            .andExpect(jsonPath("$.status").value("AGUARDANDO_RESPOSTA"))
            .andExpect(jsonPath("$.statusPrimeiroEnvio").value("LIDO"))
            .andExpect(jsonPath("$.primeiroEnvioEm").value(Instant.ofEpochSecond(INICIO_EVENTOS).toString()))
            .andExpect(jsonPath("$.primeiraEntregaEm").value(Instant.ofEpochSecond(INICIO_EVENTOS + 2).toString()))
            .andExpect(jsonPath("$.primeiraLeituraEm").value(Instant.ofEpochSecond(INICIO_EVENTOS + 3).toString()));
        assertThat(eventosWhatsapp.findAllByMetaMessageIdOrderByOcorridoEmAsc(WAMID_TESTE)).hasSize(5);
    }

    @Test
    void deveAguardarRespostaQuandoReceberSomenteConfirmacaoDeEntrega() throws Exception {
        String contatoId = vincularFormulario("Ana Teste", TELEFONE);
        var reserva = reservarContato(contatoId).andExpect(status().isCreated()).andReturn();
        devolverResultado(lerCampo(reserva, "$.reservaId"), RESULTADO_ACEITO).andExpect(status().isNoContent());

        receberEvento(dadosEvento("delivered", INICIO_EVENTOS)).andExpect(status().isNoContent());

        consultarAtendimento(lerCampo(reserva, "$.atendimentoId"))
            .andExpect(jsonPath("$.status").value("AGUARDANDO_RESPOSTA"))
            .andExpect(jsonPath("$.statusPrimeiroEnvio").value("ENTREGUE"))
            .andExpect(jsonPath("$.primeiraEntregaEm").value(Instant.ofEpochSecond(INICIO_EVENTOS).toString()))
            .andExpect(jsonPath("$.primeiroEnvioEm").doesNotExist())
            .andExpect(jsonPath("$.primeiraLeituraEm").doesNotExist());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void deveRegistrarFalhaConfirmadaEAceitarRepeticaoDoRetornoOriginal(boolean comCodigo) throws Exception {
        String contatoId = vincularFormulario("Ana Teste", TELEFONE);
        var reserva = reservarContato(contatoId).andExpect(status().isCreated()).andReturn();
        String reservaId = lerCampo(reserva, "$.reservaId");
        devolverResultado(reservaId, RESULTADO_ACEITO).andExpect(status().isNoContent());
        String falha = comCodigo
            ? """
                {"metaMessageId":"%s","status":"failed","timestamp":"%d","codigoFalha":"131026"}
                """.formatted(WAMID_TESTE, INICIO_EVENTOS)
            : dadosEvento("failed", INICIO_EVENTOS);

        receberEvento(falha).andExpect(status().isNoContent());
        devolverResultado(reservaId, RESULTADO_ACEITO).andExpect(status().isNoContent());
        reservarContato(contatoId).andExpect(status().isNoContent());

        var resultado = consultarAtendimento(lerCampo(reserva, "$.atendimentoId"))
            .andExpect(jsonPath("$.statusPrimeiroEnvio").value("FALHA"))
            .andExpect(jsonPath("$.codigoFalha").doesNotExist());
        if (comCodigo) {
            resultado.andExpect(jsonPath("$.descricaoFalhaSimplificada", containsString("não conseguiu entregar")));
        } else {
            resultado.andExpect(jsonPath("$.descricaoFalhaSimplificada", containsString("não classificada")));
        }
    }

    @Test
    void deveValidarTokenEDadosDoWebhook() throws Exception {
        mvc.perform(post(EVENTOS).contentType(MediaType.APPLICATION_JSON)
                .content(dadosEvento("read", INICIO_EVENTOS)))
            .andExpect(status().isUnauthorized());
        mvc.perform(post(EVENTOS).header(CABECALHO_TOKEN, "token-incorreto")
                .contentType(MediaType.APPLICATION_JSON)
                .content(dadosEvento("read", INICIO_EVENTOS)))
            .andExpect(status().isUnauthorized());
        receberEvento(dadosEvento("desconhecido", INICIO_EVENTOS)).andExpect(status().isBadRequest());
        receberEvento("{\"metaMessageId\":\"wamid.teste\",\"status\":\"read\",\"timestamp\":\"invalido\"}")
            .andExpect(status().isBadRequest());
        assertThat(eventosWhatsapp.findAllByMetaMessageIdOrderByOcorridoEmAsc(WAMID_TESTE)).isEmpty();
    }

    @Test
    void deveRegistrarFalhaEDeixarAProximaReservaParaOutroContato() throws Exception {
        String contatoComFalha = vincularFormulario("Ana Teste", TELEFONE);
        String outroContato = vincularFormulario("Bruno Teste", "(11) 96234-5678");

        var reserva = reservar("{}")
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.contatoId").value(contatoComFalha))
            .andReturn();
        String reservaId = lerCampo(reserva, "$.reservaId");

        devolverResultado(reservaId, "{\"codigoFalha\":\"131026\"}").andExpect(status().isNoContent());
        devolverResultado(reservaId, "{\"codigoFalha\":\"131026\"}").andExpect(status().isNoContent());
        consultarAtendimento(lerCampo(reserva, "$.atendimentoId"))
            .andExpect(jsonPath("$.statusPrimeiroEnvio").value("FALHA"))
            .andExpect(jsonPath("$.primeiroEnvioEm").doesNotExist());

        reservar("{}").andExpect(status().isCreated()).andExpect(jsonPath("$.contatoId").value(outroContato));
        reservar("{}").andExpect(status().isNoContent());
    }

    @ParameterizedTest
    @ValueSource(strings = {"CONCLUIDO", "ENCERRADO"})
    void deveEncerrarAtendimentoManualEImpedirReabertura(String statusTerminal) throws Exception {
        String contatoId = vincularFormulario("Ana Teste", TELEFONE);
        String id = lerCampo(mvc.perform(get(ATENDIMENTOS)).andReturn(), "$.content[0].id");

        atualizarStatus(id, "EM_ATENDIMENTO")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("EM_ATENDIMENTO"));
        reservarContato(contatoId).andExpect(status().isNoContent());

        atualizarStatus(id, statusTerminal)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value(statusTerminal))
            .andExpect(jsonPath("$.encerradoEm").isNotEmpty());
        atualizarStatus(id, "EM_ATENDIMENTO").andExpect(status().isConflict());
        consultarAtendimento(id).andExpect(jsonPath("$.status").value(statusTerminal));
    }

    @Test
    void deveValidarSomenteStatusFinaisExigirMotivoERegistrarResponsavel() throws Exception {
        vincularFormulario("Ana Teste", TELEFONE);
        String id = lerCampo(mvc.perform(get(ATENDIMENTOS)).andReturn(), "$.content[0].id");
        mvc.perform(patch(ATENDIMENTOS + "/{id}/status", id).principal(() -> responsavelId.toString())
                .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"EM_ATENDIMENTO\"}"))
                .andExpect(status().isBadRequest());
        atualizarStatus(id, "CONCLUIDO").andExpect(status().isConflict());
        mvc.perform(patch(ATENDIMENTOS + "/{id}/status", id).principal(() -> responsavelId.toString())
                .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"ENCERRADO\"}"))
                .andExpect(status().isBadRequest());
        atualizarStatus(id, "ENCERRADO").andExpect(status().isOk())
                .andExpect(jsonPath("$.finalizadoPor").value(responsavelId.toString()));
        atualizarStatus(id, "ENCERRADO").andExpect(status().isConflict());
    }

    @Test
    void deveResponder404ParaAtendimentoInexistente() throws Exception {
        UUID atendimentoId = UUID.randomUUID();

        mvc.perform(get(ATENDIMENTOS + "/{id}", atendimentoId))
            .andExpect(status().isNotFound());
        mvc.perform(patch(ATENDIMENTOS + "/{id}/status", atendimentoId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"ENCERRADO\",\"motivo\":\"Teste\"}"))
            .andExpect(status().isNotFound());
    }

    @Test
    void deveManterEncerramentoAoReceberConfirmacaoDeEnvioDepois() throws Exception {
        String contatoId = vincularFormulario("Ana Teste", TELEFONE);
        var reserva = reservarContato(contatoId).andExpect(status().isCreated()).andReturn();
        String atendimentoId = lerCampo(reserva, "$.atendimentoId");

        atualizarStatus(atendimentoId, "ENCERRADO").andExpect(status().isOk());
        devolverResultado(lerCampo(reserva, "$.reservaId"), RESULTADO_ACEITO).andExpect(status().isNoContent());
        receberEvento(dadosEvento("read", INICIO_EVENTOS)).andExpect(status().isNoContent());

        consultarAtendimento(atendimentoId)
            .andExpect(jsonPath("$.status").value("ENCERRADO"))
            .andExpect(jsonPath("$.statusPrimeiroEnvio").value("LIDO"));
    }

    @Test
    void deveProtegerReservaERetornoComTokenDeIntegracao() throws Exception {
        vincularFormulario("Ana Teste", TELEFONE);
        mvc.perform(post(RESERVAS).contentType(MediaType.APPLICATION_JSON).content("{}"))
            .andExpect(status().isUnauthorized());
        mvc.perform(post(RESERVAS).header(CABECALHO_TOKEN, "incorreto")
                .contentType(MediaType.APPLICATION_JSON).content("{}"))
            .andExpect(status().isUnauthorized());

        String reservaId = lerCampo(reservar("{}").andExpect(status().isCreated()).andReturn(), "$.reservaId");
        mvc.perform(put(RESERVAS + "/{id}/resultado", reservaId)
                .contentType(MediaType.APPLICATION_JSON).content("{\"metaMessageId\":\"wamid.teste\"}"))
            .andExpect(status().isUnauthorized());
        devolverResultado(UUID.randomUUID().toString(), "{\"metaMessageId\":\"wamid.teste\"}")
            .andExpect(status().isNotFound());
    }

    @Test
    void deveReservarContatoUmaVezMesmoComRequisicoesConcorrentes() throws Exception {
        String contatoId = vincularFormulario("Ana Teste", TELEFONE);
        Callable<Integer> requisicao = () -> reservarContato(contatoId).andReturn().getResponse().getStatus();
        assertThat(executarConcorrentemente(requisicao, requisicao)).containsExactlyInAnyOrder(201, 204);
    }

    @Test
    void deveAplicarEventoComCallbackRecebidoEmParalelo() throws Exception {
        String contatoId = vincularFormulario("Ana Teste", TELEFONE);
        var reserva = reservarContato(contatoId).andExpect(status().isCreated()).andReturn();
        String reservaId = lerCampo(reserva, "$.reservaId");

        var respostas = executarConcorrentemente(
            () -> receberEvento(dadosEvento("delivered", INICIO_EVENTOS)).andReturn().getResponse().getStatus(),
            () -> devolverResultado(reservaId, RESULTADO_ACEITO).andReturn().getResponse().getStatus());

        assertThat(respostas).containsExactly(204, 204);
        consultarAtendimento(lerCampo(reserva, "$.atendimentoId"))
            .andExpect(jsonPath("$.status").value("AGUARDANDO_RESPOSTA"))
            .andExpect(jsonPath("$.statusPrimeiroEnvio").value("ENTREGUE"));
        assertThat(eventosWhatsapp.findAllByMetaMessageIdOrderByOcorridoEmAsc(WAMID_TESTE))
            .singleElement().satisfies(evento -> assertThat(evento.getProcessadoEm()).isNotNull());
    }


    @Test
    void inicioManualDeveExigirBodyConfirmacaoMotivoEAutorizacao() throws Exception {
        String contatoId = vincularFormulario("Ana Teste", TELEFONE);
        String id = lerCampo(mvc.perform(get(ATENDIMENTOS)).andReturn(), "$.content[0].id");
        mvc.perform(post(ATENDIMENTOS + "/{id}/iniciar-manualmente", id).principal(() -> responsavelId.toString()))
                .andExpect(status().isBadRequest());
        for (String body : List.of("{\"confirmado\":false,\"motivo\":\"Teste\"}", "{\"confirmado\":true,\"motivo\":\" \"}")) {
            mvc.perform(post(ATENDIMENTOS + "/{id}/iniciar-manualmente", id).principal(() -> responsavelId.toString())
                    .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isBadRequest());
        }
        try (var c = fonteDeDados.getConnection(); var query = c.prepareStatement("UPDATE contatos SET autorizacao_contato=false WHERE id=?")) {
            query.setObject(1, UUID.fromString(contatoId)); query.executeUpdate();
        }
        iniciarManual(id).andExpect(status().isConflict());
        reservarContato(contatoId).andExpect(status().isNoContent());
    }

    @Test
    void resultadoIncertoDeveImpedirInicioManualSemSerConvertidoEmFalha() throws Exception {
        String contatoId = vincularFormulario("Ana Teste", TELEFONE);
        var reserva = reservarContato(contatoId).andExpect(status().isCreated()).andReturn();
        String id = lerCampo(reserva, "$.atendimentoId");
        iniciarManual(id).andExpect(status().isConflict());
        consultarAtendimento(id).andExpect(jsonPath("$.statusPrimeiroEnvio").value("EM_ENVIO"))
                .andExpect(jsonPath("$.iniciadoManualmente").value(false));
    }

    @Test
    void reservaEInicioManualConcorrentesDevemTerSomenteUmVencedor() throws Exception {
        String contatoId = vincularFormulario("Ana Teste", TELEFONE);
        String id = lerCampo(mvc.perform(get(ATENDIMENTOS)).andReturn(), "$.content[0].id");
        var resultados = executarConcorrentemente(
                () -> reservarContato(contatoId).andReturn().getResponse().getStatus(),
                () -> iniciarManual(id).andReturn().getResponse().getStatus());
        assertThat(resultados.equals(List.of(201, 409)) || resultados.equals(List.of(204, 200))).isTrue();
    }

    @Test
    void filtrosEDetalhesDevemUsarFormulariosDaSessaoSemDuplicarAtendimentos() throws Exception {
        vincularFormulario("Ana Teste", TELEFONE);
        enviarFormulario("Ana Teste", TELEFONE).andExpect(status().isCreated());
        var response = mvc.perform(get(ATENDIMENTOS).param("nome", "aNA").param("telefone", "96123")
                .param("tipo", "CULTO").param("origemId", "11111111-1111-4111-8111-111111111111")
                .param("status", "AGUARDANDO_CONTATO").param("statusPrimeiroEnvio", "PENDENTE"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.page.totalElements").value(1)).andReturn();
        consultarAtendimento(lerCampo(response, "$.content[0].id"))
                .andExpect(jsonPath("$.formularios.length()").value(2))
                .andExpect(jsonPath("$.formularios[0].origem.tipo").value("CULTO"));
        mvc.perform(get(ATENDIMENTOS).param("inicio", "2026-12-10").param("fim", "2026-12-09"))
                .andExpect(status().isBadRequest());
        mvc.perform(get(ATENDIMENTOS).param("tipo", "GI")).andExpect(status().isOk())
                .andExpect(jsonPath("$.page.totalElements").value(0));
    }

    private static List<Integer> executarConcorrentemente(Callable<Integer> primeira, Callable<Integer> segunda)
            throws Exception {
        var prontos = new CountDownLatch(2);
        var iniciar = new CountDownLatch(1);
        var executor = Executors.newFixedThreadPool(2);
        try {
            var primeiraResposta = executor.submit(() -> aguardarInicio(prontos, iniciar, primeira));
            var segundaResposta = executor.submit(() -> aguardarInicio(prontos, iniciar, segunda));
            assertThat(prontos.await(10, TimeUnit.SECONDS)).isTrue();
            iniciar.countDown();
            return List.of(primeiraResposta.get(10, TimeUnit.SECONDS), segundaResposta.get(10, TimeUnit.SECONDS));
        } finally {
            executor.shutdownNow();
        }
    }

    private static Integer aguardarInicio(CountDownLatch prontos, CountDownLatch iniciar, Callable<Integer> requisicao)
            throws Exception {
        prontos.countDown();
        if (!iniciar.await(10, TimeUnit.SECONDS)) {
            throw new IllegalStateException("As requisições concorrentes não iniciaram a tempo.");
        }
        return requisicao.call();
    }

    private ResultActions enviarFormulario(String nome, String telefone) throws Exception {
        return mvc.perform(post("/api/v1/formularios").contentType(MediaType.APPLICATION_JSON)
            .content("""
                {"nome":"%s", "telefone":"%s", "origemId":"11111111-1111-4111-8111-111111111111",
                 "tipoDecisao":"CONVERSAO"}
                """.formatted(nome, telefone)));
    }

    private String vincularFormulario(String nome, String telefone) throws Exception {
        var formulario = enviarFormulario(nome, telefone)
            .andExpect(status().isCreated())
            .andReturn();
        return lerCampo(mvc.perform(get("/api/v1/formularios/{id}", lerCampo(formulario, "$.id")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.statusTriagem").value("VINCULADO"))
            .andReturn(), "$.contatoId");
    }

    private ResultActions reservarContato(String contatoId) throws Exception {
        return reservar("{\"contatoId\":\"%s\"}".formatted(contatoId));
    }

    private ResultActions reservar(String dados) throws Exception {
        return mvc.perform(post(RESERVAS).header(CABECALHO_TOKEN, TOKEN)
            .contentType(MediaType.APPLICATION_JSON).content(dados));
    }

    private ResultActions devolverResultado(String reservaId, String dados) throws Exception {
        return mvc.perform(put(RESERVAS + "/{id}/resultado", reservaId).header(CABECALHO_TOKEN, TOKEN)
            .contentType(MediaType.APPLICATION_JSON).content(dados));
    }

    private ResultActions receberEvento(String dados) throws Exception {
        return mvc.perform(post(EVENTOS).header(CABECALHO_TOKEN, TOKEN)
            .contentType(MediaType.APPLICATION_JSON).content(dados));
    }

    private static String dadosEvento(String tipo, long timestamp) {
        return """
            {"metaMessageId":"%s","status":"%s","timestamp":"%d","telefone":"5511961234567"}
            """.formatted(WAMID_TESTE, tipo, timestamp);
    }

    private ResultActions consultarAtendimento(String id) throws Exception {
        return mvc.perform(get(ATENDIMENTOS + "/{id}", id)).andExpect(status().isOk());
    }


    private ResultActions iniciarManual(String id) throws Exception {
        return mvc.perform(post(ATENDIMENTOS + "/{id}/iniciar-manualmente", id)
                .principal(() -> responsavelId.toString()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"confirmado\":true,\"motivo\":\"Contato realizado manualmente no WhatsApp.\"}"));
    }

    private ResultActions atualizarStatus(String id, String novoStatus) throws Exception {
        if ("EM_ATENDIMENTO".equals(novoStatus)) return iniciarManual(id);
        return mvc.perform(patch(ATENDIMENTOS + "/{id}/status", id)
                .principal(() -> responsavelId.toString()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"%s\",\"motivo\":\"Finalização de teste\"}".formatted(novoStatus)));
    }

    private static String lerCampo(MvcResult resposta, String caminho) throws Exception {
        return JsonPath.read(resposta.getResponse().getContentAsString(), caminho);
    }
}
