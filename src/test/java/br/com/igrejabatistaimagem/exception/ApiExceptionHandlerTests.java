package br.com.igrejabatistaimagem.exception;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestComponent;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import br.com.igrejabatistaimagem.consolidacao.controller.ContatoController;
import br.com.igrejabatistaimagem.consolidacao.service.ContatoService;

@org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc(addFilters = false)
@WebMvcTest(ContatoController.class)
@Import(ApiExceptionHandlerTests.FalhaDeTesteController.class)
class ApiExceptionHandlerTests {

    private static final String CONTATOS = "/api/v1/contatos";
    private static final String CAMINHO_FALHA = "/teste/erro-interno";
    private static final String DETALHE_INTERNO = "detalhe interno confidencial";

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private ContatoService contatoService;

    @Test
    void deveOcultarDetalhesDaFalhaEmOutroController() throws Exception {
        mvc.perform(get(CAMINHO_FALHA))
                .andExpect(status().isInternalServerError())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(500))
                .andExpect(jsonPath("$.title").value("Erro interno"))
                .andExpect(jsonPath("$.detail").value("Ocorreu um erro interno ao processar a solicitação."))
                .andExpect(content().string(not(containsString(DETALHE_INTERNO))));
    }

    @Test
    void devePreservarMetodosPermitidosQuandoOMetodoNaoForSuportado() throws Exception {
        mvc.perform(delete(CONTATOS))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(header().string(HttpHeaders.ALLOW, containsString("GET")))
                .andExpect(header().string(HttpHeaders.ALLOW, not(containsString("POST"))));
    }

    @Test
    void devePreservarStatusDeTipoDeMidiaNaoSuportado() throws Exception {
        mvc.perform(put(CONTATOS + "/00000000-0000-4000-8000-000000000001").contentType(MediaType.TEXT_PLAIN).content("formato inválido"))
                .andExpect(status().isUnsupportedMediaType());
    }

    @Test
    void devePreservarStatusDeCaminhoInexistente() throws Exception {
        mvc.perform(get("/recurso-que-nao-existe"))
                .andExpect(status().isNotFound());
    }

    @TestComponent
    @RestController
    static class FalhaDeTesteController {

        @GetMapping(CAMINHO_FALHA)
        void falhar() {
            throw new IllegalStateException(DETALHE_INTERNO);
        }
    }
}
