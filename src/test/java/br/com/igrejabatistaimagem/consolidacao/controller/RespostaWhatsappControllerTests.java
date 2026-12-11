
package br.com.igrejabatistaimagem.consolidacao.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.Instant;
import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.jayway.jsonpath.JsonPath;

import br.com.igrejabatistaimagem.config.PostgreSqlTesteConfig;
import br.com.igrejabatistaimagem.consolidacao.enums.TipoEventoWhatsapp;
import br.com.igrejabatistaimagem.consolidacao.repository.EventoWhatsappRepository;

@SpringBootTest(properties={"integracoes.n8n.token=teste-integracao", "seguranca.admin.email=admin.fixture@example.test", "seguranca.admin.senha=Senha-Fixture-123!", "integracoes.whatsapp.phone-number-id="})
@AutoConfigureMockMvc(addFilters = false)
@Import(PostgreSqlTesteConfig.class)
class RespostaWhatsappControllerTests {

    private static final String BASE = "/api/v1/integracoes/n8n";
    private static final String RESPOSTAS = BASE + "/whatsapp/respostas";
    private static final String RESERVAS = BASE + "/primeiro-disparo/reservas";
    private static final String ATENDIMENTOS = "/api/v1/atendimentos";

    private static final String TOKEN = "teste-integracao";
    private static final String HEADER = "X-Integracao-Token";

    private static final String TELEFONE = "5511961234567";
    private static final String SEM_NONO_DIGITO = "551161234567";
    private static final String WAMID = "wamid.resposta.teste";

    @Autowired
    MockMvc mvc;

    @Autowired
    DataSource fonteDeDados;

    @Autowired
    PostgreSQLContainer postgres;

    @Autowired
    EventoWhatsappRepository eventos;

    @BeforeEach
    void limparBancoDeTeste() throws Exception {

        try (var conexao = fonteDeDados.getConnection()) {

            // Garante que estamos utilizando o banco de testes
            assertThat(conexao.getMetaData().getURL())
                    .isEqualTo(postgres.getJdbcUrl());

            try (var comando = conexao.createStatement()) {
                comando.executeUpdate("DELETE FROM eventos_whatsapp");
                comando.executeUpdate("DELETE FROM historico_correcao_formulario");
                comando.executeUpdate("DELETE FROM historico_correcao_contato");
                comando.executeUpdate("DELETE FROM tentativas_primeiro_disparo");
                comando.executeUpdate("DELETE FROM formularios");
                comando.executeUpdate("DELETE FROM atendimentos");
                comando.executeUpdate("DELETE FROM contatos");
                comando.executeUpdate("INSERT INTO origens_formulario (id,nome,tipo,ordem) VALUES ('11111111-1111-4111-8111-111111111111','Origem fixture V1','CULTO',10000) ON CONFLICT (id) DO NOTHING");
            }
        }
    }

    @Test
    void deveRegistrarRespostaSemNonoDigitoEPreservarStatusDeEnvio()
            throws Exception {

        String atendimento = prepararAtendimento();
        long horario = Instant.now().getEpochSecond();

        responder(WAMID, SEM_NONO_DIGITO, horario)
                .andExpect(status().isNoContent());

        consultar(atendimento)
                .andExpect(jsonPath("$.status").value("EM_ATENDIMENTO"))
                .andExpect(jsonPath("$.statusPrimeiroEnvio").value("LIDO"))
                .andExpect(jsonPath("$.primeiraRespostaEm").exists());

        assertThat(eventos.findAllByMetaMessageIdOrderByOcorridoEmAsc(WAMID))
                .singleElement()
                .satisfies(evento -> {
                    assertThat(evento.getTipo())
                            .isEqualTo(TipoEventoWhatsapp.RESPONDIDO);

                    assertThat(evento.getOcorridoEm())
                            .isEqualTo(Instant.ofEpochSecond(horario));

                    assertThat(evento.getProcessadoEm()).isNotNull();
                });
    }

    @Test
    void deveIgnorarDuplicidadeEManterPrimeiraResposta()
            throws Exception {

        String atendimento = prepararAtendimento();
        long horario = Instant.now().getEpochSecond();

        responder(WAMID, TELEFONE, horario)
                .andExpect(status().isNoContent());

        String primeira = JsonPath.read(
                consultar(atendimento)
                        .andReturn()
                        .getResponse()
                        .getContentAsString(),
                "$.primeiraRespostaEm");

        responder(WAMID, TELEFONE, horario)
                .andExpect(status().isNoContent());

        responder(WAMID, TELEFONE, horario + 30)
                .andExpect(status().isNoContent());
        responder("wamid.segunda", TELEFONE, horario + 60)
                .andExpect(status().isNoContent());

        assertThat(eventos.findAllByMetaMessageIdOrderByOcorridoEmAsc(WAMID))
                .hasSize(1);

        consultar(atendimento)
                .andExpect(jsonPath("$.status").value("EM_ATENDIMENTO"))
                .andExpect(jsonPath("$.statusPrimeiroEnvio").value("LIDO"))
                .andExpect(jsonPath("$.primeiraRespostaEm").value(primeira));
    }

    @Test
    void naoDeveAssociarRespostaOcorridaAntesDoAtendimento() throws Exception {
        long anterior = Instant.now().minusSeconds(60).getEpochSecond();
        String atendimento = prepararAtendimento();

        responder(WAMID, TELEFONE, anterior)
                .andExpect(status().isNoContent());

        consultar(atendimento)
                .andExpect(jsonPath("$.status").value("AGUARDANDO_RESPOSTA"))
                .andExpect(jsonPath("$.primeiraRespostaEm").doesNotExist());

        assertThat(eventos.findAllByMetaMessageIdOrderByOcorridoEmAsc(WAMID))
                .singleElement()
                .satisfies(evento -> assertThat(evento.getProcessadoEm()).isNotNull());
    }

    @Test
    void naoDeveReabrirAtendimentoConcluido() throws Exception {

        String atendimento = prepararAtendimento();
        String admin;
        try (var c = fonteDeDados.getConnection(); var q = c.createStatement();
                var rs = q.executeQuery("SELECT id FROM usuarios WHERE perfil='ADMIN'")) {
            rs.next(); admin = rs.getString(1);
        }
        mvc.perform(post(ATENDIMENTOS + "/{id}/iniciar-manualmente", atendimento)
                .principal(() -> admin).contentType(MediaType.APPLICATION_JSON)
                .content("{\"confirmado\":true,\"motivo\":\"Contato confirmado no WhatsApp\"}"))
                .andExpect(status().isOk());

        mvc.perform(patch(ATENDIMENTOS + "/{id}/status", atendimento).principal(() -> admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"CONCLUIDO\"}"))
                .andExpect(status().isOk());

        responder(WAMID, TELEFONE, Instant.now().getEpochSecond())
                .andExpect(status().isNoContent());

        consultar(atendimento)
                .andExpect(jsonPath("$.status").value("CONCLUIDO"))
                .andExpect(jsonPath("$.primeiraRespostaEm").doesNotExist());
    }

    @Test
    void deveRegistrarRespostaDesconhecidaSemCriarContato()
            throws Exception {

        responder(WAMID, TELEFONE, Instant.now().getEpochSecond())
                .andExpect(status().isNoContent());

        assertThat(eventos.findAllByMetaMessageIdOrderByOcorridoEmAsc(WAMID))
                .singleElement()
                .satisfies(evento ->
                        assertThat(evento.getProcessadoEm()).isNull());

        mvc.perform(get(ATENDIMENTOS))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page.totalElements").value(0));
    }

    @Test
    void deveExigirToken() throws Exception {

        mvc.perform(post(RESPOSTAS)
                .contentType(MediaType.APPLICATION_JSON)
                .content(dados(WAMID, TELEFONE, Instant.now().getEpochSecond())))
                .andExpect(status().isUnauthorized());
        mvc.perform(post(RESPOSTAS)
                .header(HEADER, "token-incorreto")
                .contentType(MediaType.APPLICATION_JSON)
                .content(dados(WAMID, TELEFONE, Instant.now().getEpochSecond())))
                .andExpect(status().isUnauthorized());
    }

    // Métodos auxiliares dos testes

    private String prepararAtendimento() throws Exception {

        mvc.perform(post("/api/v1/formularios")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {
                            "nome": "Contato Teste",
                            "telefone": "+%s", "origemId":"11111111-1111-4111-8111-111111111111",
                            "tipoDecisao":"CONVERSAO"
                        }
                        """.formatted(TELEFONE)))
                .andExpect(status().isCreated());

        String reserva = mvc.perform(post(RESERVAS)
                .header(HEADER, TOKEN)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();

        String reservaId = JsonPath.read(reserva, "$.reservaId");
        String atendimentoId = JsonPath.read(reserva, "$.atendimentoId");

        mvc.perform(put(RESERVAS + "/{id}/resultado", reservaId)
                .header(HEADER, TOKEN)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"metaMessageId\":\"wamid.saida\"}"))
                .andExpect(status().isNoContent());

        mvc.perform(post(BASE + "/whatsapp/eventos")
                .header(HEADER, TOKEN)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {
                            "metaMessageId": "wamid.saida",
                            "status": "read",
                            "timestamp": "%d"
                        }
                        """.formatted(Instant.now().getEpochSecond())))
                .andExpect(status().isNoContent());

        return atendimentoId;
    }

    private ResultActions responder(
            String id, String telefone, long horario) throws Exception {

        return mvc.perform(post(RESPOSTAS)
                .header(HEADER, TOKEN)
                .contentType(MediaType.APPLICATION_JSON)
                .content(dados(id, telefone, horario)));
    }

    private static String dados(
            String id, String telefone, long horario) {

        return """
                {
                    "metaMessageId": "%s",
                    "telefone": "%s",
                    "timestamp": "%d",
                    "phoneNumberId": "123456789"
                }
                """.formatted(id, telefone, horario);
    }

    private ResultActions consultar(String id) throws Exception {

        return mvc.perform(get(ATENDIMENTOS + "/{id}", id))
                .andExpect(status().isOk());
    }
}
