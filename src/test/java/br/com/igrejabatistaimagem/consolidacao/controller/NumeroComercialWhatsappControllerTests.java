package br.com.igrejabatistaimagem.consolidacao.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
import org.testcontainers.postgresql.PostgreSQLContainer;

import br.com.igrejabatistaimagem.config.PostgreSqlTesteConfig;
import br.com.igrejabatistaimagem.consolidacao.repository.EventoWhatsappRepository;

@SpringBootTest(properties = {
    "integracoes.n8n.token=token-integracao-teste",
    "integracoes.whatsapp.phone-number-id=numero-comercial-autorizado",
    "seguranca.admin.email=admin.fixture@example.test",
    "seguranca.admin.senha=Senha-Fixture-123!"
})
@AutoConfigureMockMvc(addFilters = false)
@Import(PostgreSqlTesteConfig.class)
class NumeroComercialWhatsappControllerTests {

    private static final String BASE = "/api/v1/integracoes/n8n";
    private static final String TOKEN = "token-integracao-teste";
    private static final String CABECALHO_TOKEN = "X-Integracao-Token";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private DataSource fonteDeDados;

    @Autowired
    private PostgreSQLContainer postgres;

    @Autowired
    private EventoWhatsappRepository eventos;

    @BeforeEach
    void limparEventosDeTeste() throws Exception {
        try (var conexao = fonteDeDados.getConnection()) {
            assertThat(conexao.getMetaData().getURL()).isEqualTo(postgres.getJdbcUrl());
        }
        eventos.deleteAllInBatch();
    }

    @Test
    void deveValidarNumeroComercialNosEventos() throws Exception {
        long timestamp = Instant.now().getEpochSecond();
        enviarEvento(timestamp, "numero-comercial-autorizado")
            .andExpect(status().isNoContent());
        enviarEvento(timestamp + 1, null).andExpect(status().isBadRequest());
        enviarEvento(timestamp + 2, "numero-comercial-incorreto").andExpect(status().isBadRequest());

        assertThat(eventos.findAll()).hasSize(1);
    }

    @Test
    void deveValidarNumeroComercialNasRespostas() throws Exception {
        long timestamp = Instant.now().getEpochSecond();
        enviarResposta(timestamp, "numero-comercial-autorizado")
            .andExpect(status().isNoContent());
        enviarResposta(timestamp + 1, null).andExpect(status().isBadRequest());
        enviarResposta(timestamp + 2, "numero-comercial-incorreto").andExpect(status().isBadRequest());

        assertThat(eventos.findAll()).hasSize(1);
    }

    private org.springframework.test.web.servlet.ResultActions enviarEvento(long timestamp, String phoneNumberId)
            throws Exception {
        return mvc.perform(post(BASE + "/whatsapp/eventos")
            .header(CABECALHO_TOKEN, TOKEN)
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                {
                  "metaMessageId":"wamid.evento-%d",
                  "status":"delivered",
                  "timestamp":"%d",
                  "phoneNumberId":%s
                }
                """.formatted(timestamp, timestamp, jsonString(phoneNumberId))));
    }

    private org.springframework.test.web.servlet.ResultActions enviarResposta(long timestamp, String phoneNumberId)
            throws Exception {
        return mvc.perform(post(BASE + "/whatsapp/respostas")
            .header(CABECALHO_TOKEN, TOKEN)
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                {
                  "metaMessageId":"wamid.resposta-%d",
                  "telefone":"5511961234567",
                  "timestamp":"%d",
                  "phoneNumberId":%s
                }
                """.formatted(timestamp, timestamp, jsonString(phoneNumberId))));
    }

    private static String jsonString(String valor) {
        return valor == null ? "null" : "\"" + valor + "\"";
    }
}
