package br.com.igrejabatistaimagem.usuarios.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.web.server.ResponseStatusException;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.jayway.jsonpath.JsonPath;

import br.com.igrejabatistaimagem.config.PostgreSqlTesteConfig;
import br.com.igrejabatistaimagem.usuarios.dto.request.UsuarioRequest;
import br.com.igrejabatistaimagem.usuarios.enums.PerfilUsuario;
import br.com.igrejabatistaimagem.usuarios.repository.UsuarioRepository;
import br.com.igrejabatistaimagem.usuarios.service.UsuarioService;

@SpringBootTest(properties = {
    "seguranca.admin.email=admin@example.test",
    "seguranca.admin.senha=Senha-Ficticia-123!",
    "integracoes.whatsapp.phone-number-id="
})
@AutoConfigureMockMvc
@Import(PostgreSqlTesteConfig.class)
class UsuarioControllerTests {

    private static final String USUARIOS = "/api/v1/usuarios";
    private static final String AUTH = "/api/v1/auth";
    private static final String SENHA = "Senha-Ficticia-123!";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private UsuarioService usuarios;

    @Autowired
    private UsuarioRepository repositorio;

    @Autowired
    private DataSource fonteDeDados;

    @Autowired
    private PostgreSQLContainer postgres;

    private String tokenAdmin;
    private String tokenSecretaria;
    private UUID adminId;
    private UUID secretariaId;

    @BeforeEach
    void prepararUsuarios() throws Exception {
        try (var conexao = fonteDeDados.getConnection()) {
            assertThat(conexao.getMetaData().getURL()).isEqualTo(postgres.getJdbcUrl());
        }
        repositorio.deleteAllInBatch();
        usuarios.criarAdministradorInicial("admin@example.test", SENHA);
        adminId = repositorio.findByEmail("admin@example.test").orElseThrow().getId();
        var secretaria = usuarios.cadastrar(new UsuarioRequest(
                "Secretaria de Teste", "secretaria@example.test", SENHA, PerfilUsuario.SECRETARIA), adminId, 0L);
        secretariaId = secretaria.id();
        tokenAdmin = autenticar("admin@example.test", SENHA);
        tokenSecretaria = autenticar("secretaria@example.test", SENHA);
    }

    @Test
    void deveNormalizarEmailEAutenticarUsuarioCriado() throws Exception {
        criarUsuario("""
                {"nome":"Conta Teste","email":"Conta.Nova@EXAMPLE.TEST","senha":"Senha123","perfil":"SECRETARIA"}
                """).andExpect(status().isCreated())
            .andExpect(jsonPath("$.email").value("conta.nova@example.test"))
            .andExpect(jsonPath("$.senha").doesNotExist())
            .andExpect(jsonPath("$.senhaHash").doesNotExist());

        mvc.perform(post(AUTH + "/login").contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"email":"CONTA.NOVA@example.test","senha":"Senha123"}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.accessToken").isNotEmpty())
            .andExpect(jsonPath("$.usuario.senha").doesNotExist())
            .andExpect(jsonPath("$.usuario.senhaHash").doesNotExist());
    }

    @Test
    void deveRejeitarLoginIncorretoUsuarioInexistenteEContaInativa() throws Exception {
        var inativo = usuarios.cadastrar(new UsuarioRequest(
                "Conta Inativa", "inativa@example.test", SENHA, PerfilUsuario.SECRETARIA), adminId, 0L);
        usuarios.alterarAtivo(inativo.id(), false, adminId, 0L);

        tentarLogin("secretaria@example.test", "senha-incorreta").andExpect(status().isUnauthorized());
        tentarLogin("ausente@example.test", SENHA).andExpect(status().isUnauthorized());
        tentarLogin("inativa@example.test", SENHA).andExpect(status().isUnauthorized());
    }

    @Test
    void deveRejeitarEmailDuplicadoSemDiferenciarMaiusculas() throws Exception {
        criarUsuario("""
                {"nome":"Duplicada","email":"ADMIN@EXAMPLE.TEST","senha":"Senha123","perfil":"SECRETARIA"}
                """)
            .andExpect(status().isConflict());
    }

    @Test
    void deveRejeitarSenhaComMenosDeOitoCaracteres() throws Exception {
        criarUsuario("""
                {"nome":"Senha Curta","email":"senha.curta@example.test","senha":"Senha12","perfil":"SECRETARIA"}
                """)
            .andExpect(status().isBadRequest());
    }

    @Test
    void devePermitirConsultarUsuarioSemExporDadosDeSenha() throws Exception {
        mvc.perform(get(USUARIOS + "/{id}", secretariaId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenAdmin))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.id").value(secretariaId.toString()))
            .andExpect(jsonPath("$.senha").doesNotExist())
            .andExpect(jsonPath("$.senhaHash").doesNotExist());

        mvc.perform(get(USUARIOS + "/{id}", UUID.randomUUID())
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenAdmin))
            .andExpect(status().isNotFound());
    }

    @Test
    void devePermitirAdminESecretariaConsultarUsuarioEPaginarContas() throws Exception {
        mvc.perform(get(USUARIOS + "/{id}", secretariaId))
            .andExpect(status().isUnauthorized());
        mvc.perform(get(USUARIOS + "/{id}", adminId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenSecretaria))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.perfil").value("ADMIN"))
            .andExpect(jsonPath("$.senhaHash").doesNotExist());

        for (String token : List.of(tokenAdmin, tokenSecretaria)) {
            mvc.perform(get(USUARIOS).param("page", "0").param("size", "1").param("sort", "email,asc")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].email").value("admin@example.test"))
                .andExpect(jsonPath("$.content[0].senhaHash").doesNotExist())
                .andExpect(jsonPath("$.page.size").value(1))
                .andExpect(jsonPath("$.page.totalElements").value(2));
        }
    }

    @Test
    void naoDevePermitirDesativarAPropriaConta() throws Exception {
        mvc.perform(patch(USUARIOS + "/{id}/ativo", adminId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenAdmin)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"ativo\":false}"))
            .andExpect(status().isConflict());

        mvc.perform(get(AUTH + "/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenAdmin))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.ativo").value(true));
    }

    @Test
    void deveRecusarSenhaAtualIncorretaSemAlterarCredenciais() throws Exception {
        mvc.perform(patch(AUTH + "/senha")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenSecretaria)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"atual":"senha-incorreta","nova":"Senha-Nova-123!"}
                    """))
            .andExpect(status().isUnauthorized());

        tentarLogin("secretaria@example.test", SENHA).andExpect(status().isOk());
    }

    @Test
    void devePermitirSecretariaGerenciarSecretariaEUsuario() throws Exception {
        for (PerfilUsuario perfil : List.of(PerfilUsuario.SECRETARIA, PerfilUsuario.USUARIO)) {
            String email = perfil.name().toLowerCase(Locale.ROOT) + ".novo@example.test";
            var resposta = criarUsuario(tokenSecretaria, email, SENHA, perfil)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.perfil").value(perfil.name()))
                .andExpect(jsonPath("$.senha").doesNotExist())
                .andExpect(jsonPath("$.senhaHash").doesNotExist())
                .andReturn().getResponse();
            UUID id = UUID.fromString(JsonPath.read(resposta.getContentAsString(), "$.id"));

            String tokenInicial = autenticar(email, SENHA);
            alterarAtivacao(tokenSecretaria, id, false)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ativo").value(false));
            tentarLogin(email, SENHA).andExpect(status().isUnauthorized());

            alterarAtivacao(tokenSecretaria, id, true)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ativo").value(true));
            consultarProprioPerfil(tokenInicial).andExpect(status().isUnauthorized());
            consultarProprioPerfil(autenticar(email, SENHA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.perfil").value(perfil.name()));
        }
        alterarAtivacao(tokenSecretaria, secretariaId, false).andExpect(status().isConflict());
    }

    @Test
    void deveProtegerAtivacaoExclusaoEPerfilDoAdministrador() throws Exception {
        alterarAtivacao(tokenSecretaria, adminId, false).andExpect(status().isForbidden());
        alterarAtivacao(tokenSecretaria, adminId, true).andExpect(status().isForbidden());
        alterarAtivacao(tokenAdmin, adminId, true).andExpect(status().isForbidden());

        mvc.perform(delete(USUARIOS + "/{id}", adminId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenAdmin))
            .andExpect(status().isMethodNotAllowed());
        mvc.perform(patch(USUARIOS + "/{id}", adminId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenAdmin)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"perfil":"SECRETARIA"}
                        """))
            .andExpect(status().isMethodNotAllowed());

        var admin = repositorio.findById(adminId).orElseThrow();
        assertThat(admin.getPerfil()).isEqualTo(PerfilUsuario.ADMIN);
        assertThat(admin.isAtivo()).isTrue();
    }

    @Test
    void usuarioDeveAcessarApenasOProprioPerfilEAlterarAPropriaSenha() throws Exception {
        String email = "usuario@example.test";
        var usuario = usuarios.cadastrar(new UsuarioRequest("Usuario Teste", email, SENHA, PerfilUsuario.USUARIO),
                adminId, 0L);
        String token = autenticar(email, SENHA);

        consultarProprioPerfil(token).andExpect(status().isOk())
            .andExpect(jsonPath("$.id").value(usuario.id().toString()))
            .andExpect(jsonPath("$.perfil").value("USUARIO"))
            .andExpect(jsonPath("$.senha").doesNotExist())
            .andExpect(jsonPath("$.senhaHash").doesNotExist());

        for (String rota : List.of(USUARIOS, USUARIOS + "/" + usuario.id(), "/api/v1/atendimentos",
                "/api/v1/contatos", "/api/v1/formularios", "/api/v1/formularios/origens/administracao",
                "/api/v1/relatorios/pessoas", "/api/v1/relatorios/atendimentos", "/api/v1/relatorios/formularios")) {
            mvc.perform(get(rota).header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isForbidden());
        }
        criarUsuario(token, "bloqueado@example.test", SENHA, PerfilUsuario.USUARIO)
            .andExpect(status().isForbidden());
        alterarAtivacao(token, secretariaId, false).andExpect(status().isForbidden());

        String senhaNova = "Nova1234";
        trocarSenha(token, SENHA, senhaNova).andExpect(status().isNoContent());
        consultarProprioPerfil(token).andExpect(status().isUnauthorized());
        tentarLogin(email, SENHA).andExpect(status().isUnauthorized());
        consultarProprioPerfil(autenticar(email, senhaNova)).andExpect(status().isOk());
    }

    @Test
    void deveRevalidarVersaoDoSolicitanteMesmoAposReativacao() {
        usuarios.alterarAtivo(secretariaId, false, adminId, 0L);
        usuarios.alterarAtivo(secretariaId, true, adminId, 0L);
        var requisicao = new UsuarioRequest("Conta Teste", "sessao.antiga@example.test", SENHA, PerfilUsuario.USUARIO);

        assertThatThrownBy(() -> usuarios.cadastrar(requisicao, secretariaId, 0L))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        erro -> assertThat(erro.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED));
        assertThat(repositorio.findByEmail(requisicao.email())).isEmpty();
    }

    @Test
    void devePreservarSenhaAlteradaAoRepetirCriacaoInicial() throws Exception {
        String emailAdmin = "admin@example.test";
        String senhaNova = "Senha-Admin-Renovada-123!";
        trocarSenha(tokenAdmin, SENHA, senhaNova).andExpect(status().isNoContent());
        String hashNovo = repositorio.findById(adminId).orElseThrow().getSenhaHash();

        usuarios.criarAdministradorInicial(emailAdmin, SENHA);
        usuarios.criarAdministradorInicial("outro.admin@example.test", SENHA);
        usuarios.criarAdministradorInicial("", "");

        assertThat(repositorio.findById(adminId).orElseThrow().getSenhaHash()).isEqualTo(hashNovo);
        assertThat(repositorio.findByEmail("outro.admin@example.test")).isEmpty();
        assertThat(repositorio.findAll()).filteredOn(usuario -> usuario.getPerfil() == PerfilUsuario.ADMIN)
                .hasSize(1);
        consultarProprioPerfil(tokenAdmin).andExpect(status().isUnauthorized());
        tentarLogin(emailAdmin, SENHA).andExpect(status().isUnauthorized());
        tentarLogin(emailAdmin, senhaNova).andExpect(status().isOk());
    }

    @Test
    void deveCriarApenasUmAdminEmInicializacoesConcorrentesComOutrasContas() throws Exception {
        repositorio.deleteById(adminId);

        String email = "admin.concorrente@example.test";
        String outraSenha = "Outra-Senha-Concorrente-123!";
        var prontas = new CountDownLatch(2);
        var iniciar = new CountDownLatch(1);
        var executor = Executors.newFixedThreadPool(2);
        try {
            var primeira = executor.submit(criacaoInicialConcorrente(prontas, iniciar, email, SENHA));
            var segunda = executor.submit(criacaoInicialConcorrente(prontas, iniciar, email, outraSenha));
            assertThat(prontas.await(5, TimeUnit.SECONDS)).isTrue();
            iniciar.countDown();

            primeira.get(10, TimeUnit.SECONDS);
            segunda.get(10, TimeUnit.SECONDS);
        } finally {
            executor.shutdownNow();
        }

        assertThat(repositorio.findAll()).filteredOn(usuario -> usuario.getPerfil() == PerfilUsuario.ADMIN)
                .singleElement().satisfies(usuario -> {
                    assertThat(usuario.isAtivo()).isTrue();
                    assertThat(usuario.getEmail()).isEqualTo(email);
                });
        assertThat(repositorio.findById(secretariaId)).isPresent();
        int loginComPrimeiraSenha = tentarLogin(email, SENHA).andReturn().getResponse().getStatus();
        int loginComSegundaSenha = tentarLogin(email, outraSenha).andReturn().getResponse().getStatus();
        assertThat(List.of(loginComPrimeiraSenha, loginComSegundaSenha))
                .containsExactlyInAnyOrder(HttpStatus.OK.value(), HttpStatus.UNAUTHORIZED.value());
    }

    @Test
    void deveSinalizarConfiguracaoAusenteOuEmailEmUsoQuandoNaoHaAdministrador() {
        repositorio.deleteById(adminId);

        assertThatThrownBy(() -> usuarios.criarAdministradorInicial("", ""))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("ADMIN_EMAIL")
                .hasMessageContaining("ADMIN_PASSWORD");
        assertThatThrownBy(() -> usuarios.criarAdministradorInicial("secretaria@example.test", SENHA))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("ADMIN_EMAIL já está em uso por outra conta");
        assertThat(repositorio.findAll()).filteredOn(usuario -> usuario.getPerfil() == PerfilUsuario.ADMIN)
                .isEmpty();
        assertThat(repositorio.findById(secretariaId)).isPresent();
    }

    @Test
    void deveRespeitarLimiteDeBytesNoCadastroENoLogin() throws Exception {
        String email = "limite.cadastro@example.test";
        String senhaLimite = "\u00e9".repeat(36);
        String senhaAcimaDoLimite = senhaLimite + "x";

        criarUsuario(tokenAdmin, email, senhaAcimaDoLimite, PerfilUsuario.USUARIO)
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.detail", containsString("8 caracteres")));
        assertThat(repositorio.findByEmail(email)).isEmpty();
        criarUsuario(tokenAdmin, email, senhaLimite, PerfilUsuario.USUARIO).andExpect(status().isCreated());

        tentarLogin(email, senhaAcimaDoLimite).andExpect(status().isUnauthorized());
        tentarLogin(email, senhaLimite).andExpect(status().isOk());
    }

    @Test
    void deveRespeitarMinimoELimiteDeBytesNaTrocaDeSenha() throws Exception {
        String senhaLimite = "\u00e9".repeat(36);

        trocarSenha(tokenSecretaria, SENHA, "Senha12").andExpect(status().isBadRequest());
        trocarSenha(tokenSecretaria, SENHA, senhaLimite + "x")
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.detail", containsString("72 bytes")));
        consultarProprioPerfil(tokenSecretaria).andExpect(status().isOk());

        trocarSenha(tokenSecretaria, SENHA, senhaLimite).andExpect(status().isNoContent());
        String tokenNovo = autenticar("secretaria@example.test", senhaLimite);
        trocarSenha(tokenNovo, senhaLimite + "x", "Nova1234").andExpect(status().isUnauthorized());
        consultarProprioPerfil(tokenNovo).andExpect(status().isOk());
    }

    private Callable<Void> criacaoInicialConcorrente(CountDownLatch prontas, CountDownLatch iniciar,
            String email, String senha) {
        return () -> {
            prontas.countDown();
            if (!iniciar.await(5, TimeUnit.SECONDS)) {
                throw new IllegalStateException("As inicializações concorrentes não foram liberadas.");
            }
            usuarios.criarAdministradorInicial(email, senha);
            return null;
        };
    }

    private ResultActions alterarAtivacao(String token, UUID id, boolean ativo) throws Exception {
        return mvc.perform(patch(USUARIOS + "/{id}/ativo", id)
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"ativo\":" + ativo + "}"));
    }

    private ResultActions consultarProprioPerfil(String token) throws Exception {
        return mvc.perform(get(AUTH + "/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
    }

    private ResultActions trocarSenha(String token, String atual, String nova) throws Exception {
        return mvc.perform(patch(AUTH + "/senha").header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                {"atual":"%s","nova":"%s"}
                """.formatted(atual, nova)));
    }

    private ResultActions criarUsuario(String token, String email, String senha, PerfilUsuario perfil) throws Exception {
        return criarUsuario(token, """
            {"nome":"Conta de Teste","email":"%s","senha":"%s","perfil":"%s"}
            """.formatted(email, senha, perfil.name()));
    }

    private ResultActions criarUsuario(String json) throws Exception {
        return criarUsuario(tokenAdmin, json);
    }

    private ResultActions criarUsuario(String token, String json) throws Exception {
        return mvc.perform(post(USUARIOS)
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
            .contentType(MediaType.APPLICATION_JSON)
            .content(json));
    }

    private ResultActions tentarLogin(String email, String senha)
            throws Exception {
        return mvc.perform(post(AUTH + "/login")
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                {"email":"%s","senha":"%s"}
                """.formatted(email, senha)));
    }

    private String autenticar(String email, String senha) throws Exception {
        var resposta = tentarLogin(email, senha).andExpect(status().isOk()).andReturn();
        return JsonPath.read(resposta.getResponse().getContentAsString(), "$.accessToken");
    }
}
