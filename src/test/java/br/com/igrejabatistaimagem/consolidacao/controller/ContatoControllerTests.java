package br.com.igrejabatistaimagem.consolidacao.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.net.URI;
import java.util.UUID;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.postgresql.PostgreSQLContainer;

import br.com.igrejabatistaimagem.config.PostgreSqlTesteConfig;
import br.com.igrejabatistaimagem.consolidacao.repository.ContatoRepository;

@SpringBootTest(properties={"seguranca.admin.email=admin.fixture@example.test", "seguranca.admin.senha=Senha-Fixture-123!", "integracoes.whatsapp.phone-number-id="})
@AutoConfigureMockMvc(addFilters = false)
@Import(PostgreSqlTesteConfig.class)
class ContatoControllerTests {

    private static final String CONTATOS = "/api/v1/contatos";
    private static final String BUSCA_POR_TELEFONE = CONTATOS + "/por-telefone";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ContatoRepository contatos;

    @Autowired
    private DataSource fonteDeDados;

    @Autowired
    private PostgreSQLContainer postgres;

    private UUID responsavelId;

    @BeforeEach
    void prepararBancoDeTeste() throws Exception {
        try (var conexao = fonteDeDados.getConnection(); var comando = conexao.createStatement()) {
            assertThat(conexao.getMetaData().getURL()).isEqualTo(postgres.getJdbcUrl());
            comando.executeUpdate("DELETE FROM historico_correcao_contato");
            comando.executeUpdate("DELETE FROM historico_correcao_formulario");
            comando.executeUpdate("DELETE FROM tentativas_primeiro_disparo");
            comando.executeUpdate("DELETE FROM formularios");
            comando.executeUpdate("DELETE FROM atendimentos");
            comando.executeUpdate("DELETE FROM contatos");
            try (var admins = comando.executeQuery("SELECT id FROM usuarios WHERE perfil = 'ADMIN' ORDER BY criado_em LIMIT 1")) {
                assertThat(admins.next()).isTrue();
                responsavelId = admins.getObject(1, UUID.class);
            }
        }
    }

    @Test
    void deveCadastrarComDadosOpcionaisAusentesEConsultarPorIdEPeloTelefone() throws Exception {
        var resultado = enviarCadastro("  Ana Teste  ", "(11) 96123-4567")
            .andExpect(status().isCreated())
            .andExpect(header().exists(HttpHeaders.LOCATION))
            .andExpect(jsonPath("$.id").isNotEmpty())
            .andExpect(jsonPath("$.nome").value("Ana Teste"))
            .andExpect(jsonPath("$.telefone").value("+5511961234567"))
            .andExpect(jsonPath("$.idade").doesNotExist())
            .andExpect(jsonPath("$.bairro").doesNotExist())
            .andExpect(jsonPath("$.criadoEm").isNotEmpty())
            .andExpect(jsonPath("$.atualizadoEm").isNotEmpty())
            .andReturn();

        URI localizacao = localizacaoDoContato(resultado);
        String id = localizacao.getPath().substring(CONTATOS.length() + 1);

        mvc.perform(get(localizacao))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.id").value(id))
            .andExpect(jsonPath("$.nome").value("Ana Teste"));

        mvc.perform(get(BUSCA_POR_TELEFONE).param("telefone", "11 96123-4567"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.id").value(id))
            .andExpect(jsonPath("$.telefone").value("+5511961234567"));
    }

    @Test
    void deveListarContatosComPaginacao() throws Exception {
        cadastrarContato("Bruno Teste", "(11) 96234-5678");
        cadastrarContato("Ana Teste", "(11) 96123-4567");

        mvc.perform(get(CONTATOS).param("page", "0").param("size", "1").param("sort", "nome,asc"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.content.length()").value(1))
            .andExpect(jsonPath("$.content[0].nome").value("Ana Teste"))
            .andExpect(jsonPath("$.page.size").value(1))
            .andExpect(jsonPath("$.page.totalElements").value(2))
            .andExpect(jsonPath("$.page.totalPages").value(2));
    }

    @Test
    void deveRejeitarCampoDesconhecidoNaOrdenacao() throws Exception {
        mvc.perform(get(CONTATOS).param("sort", "campoInexistente,asc"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.title").value("Parâmetro inválido"));
    }

    @Test
    void deveRejeitarNomeETelefoneVaziosEIdadeNegativa() throws Exception {
        mvc.perform(post(CONTATOS)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"nome": " ", "telefone": "", "idade": -1}
                    """))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.erros.nome").exists())
            .andExpect(jsonPath("$.erros.telefone").exists())
            .andExpect(jsonPath("$.erros.idade").exists());
    }

    @Test
    void deveRejeitarIdadeFracionaria() throws Exception {
        mvc.perform(post(CONTATOS)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"nome": "Ana Teste", "telefone": "(11) 96123-4567", "idade": -0.5}
                    """))
            .andExpect(status().isBadRequest());
        assertThat(contatos.count()).isZero();
    }

    @Test
    void deveRejeitarTelefoneInvalido() throws Exception {
        enviarCadastro("Ana Teste", "123").andExpect(status().isBadRequest());
        assertThat(contatos.count()).isZero();
    }

    @Test
    void deveRejeitarCadastroComTelefoneJaUtilizadoEmOutraFormatacao() throws Exception {
        URI contatoOriginal = cadastrarContato("Ana Teste", "(11) 96123-4567");

        enviarCadastro("Bruno Teste", "+55 11 96123-4567").andExpect(status().isConflict());
        assertThat(contatos.count()).isEqualTo(1);

        mvc.perform(get(contatoOriginal))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.nome").value("Ana Teste"));
    }

    @Test
    void deveAtualizarContatoMantendoOIdentificador() throws Exception {
        URI contatoOriginal = cadastrarContato("Ana Teste", "(11) 96123-4567");
        String id = contatoOriginal.getPath().substring(CONTATOS.length() + 1);

        mvc.perform(put(contatoOriginal)
                .principal(() -> responsavelId.toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"nome": "Ana Atualizada", "telefone": "(11) 96234-5678", "idade": 27, "bairro": "Centro"}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.id").value(id))
            .andExpect(jsonPath("$.nome").value("Ana Atualizada"))
            .andExpect(jsonPath("$.telefone").value("+5511962345678"))
            .andExpect(jsonPath("$.idade").value(27))
            .andExpect(jsonPath("$.bairro").value("Centro"))
            .andExpect(jsonPath("$.atualizadoEm").isNotEmpty());

        mvc.perform(get(BUSCA_POR_TELEFONE).param("telefone", "(11) 96123-4567"))
            .andExpect(status().isNotFound());
        mvc.perform(get(BUSCA_POR_TELEFONE).param("telefone", "(11) 96234-5678"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.id").value(id));
    }

    @Test
    void devePreservarContatoQuandoNovoTelefoneJaEstiverEmUso() throws Exception {
        URI contatoOriginal = cadastrarContato("Ana Teste", "(11) 96123-4567");
        cadastrarContato("Bruno Teste", "(11) 96234-5678");

        mvc.perform(put(contatoOriginal)
                .principal(() -> responsavelId.toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"nome": "Ana Alterada", "telefone": "(11) 96234-5678"}
                    """))
            .andExpect(status().isConflict());

        mvc.perform(get(contatoOriginal))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.nome").value("Ana Teste"))
            .andExpect(jsonPath("$.telefone").value("+5511961234567"));
    }

    @Test
    void deveResponder404AoConsultarOuEditarContatoInexistente() throws Exception {
        UUID id = UUID.randomUUID();

        mvc.perform(get(CONTATOS + "/{id}", id)).andExpect(status().isNotFound());
        mvc.perform(get(BUSCA_POR_TELEFONE).param("telefone", "(11) 96123-4567"))
            .andExpect(status().isNotFound());
        mvc.perform(put(CONTATOS + "/{id}", id)
                .principal(() -> responsavelId.toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"nome": "Ana Teste", "telefone": "(11) 96123-4567"}
                    """))
            .andExpect(status().isNotFound());
    }

    private ResultActions enviarCadastro(String nome, String telefone) throws Exception {
        return mvc.perform(post(CONTATOS)
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                {"nome": "%s", "telefone": "%s"}
                """.formatted(nome, telefone)));
    }

    private URI cadastrarContato(String nome, String telefone) throws Exception {
        return localizacaoDoContato(enviarCadastro(nome, telefone)
            .andExpect(status().isCreated())
            .andExpect(header().exists(HttpHeaders.LOCATION))
            .andReturn());
    }

    private URI localizacaoDoContato(MvcResult resultado) {
        URI localizacao = URI.create(resultado.getResponse().getHeader(HttpHeaders.LOCATION));
        assertThat(localizacao.getPath()).matches(CONTATOS + "/[0-9a-f-]{36}");
        return localizacao;
    }
}
