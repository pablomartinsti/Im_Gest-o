package br.com.igrejabatistaimagem.consolidacao.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.assertj.core.api.Assertions.assertThat;
import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import com.jayway.jsonpath.JsonPath;
import br.com.igrejabatistaimagem.config.PostgreSqlTesteConfig;
import br.com.igrejabatistaimagem.config.SegurancaConfig;
import br.com.igrejabatistaimagem.usuarios.dto.request.UsuarioRequest;
import br.com.igrejabatistaimagem.usuarios.enums.PerfilUsuario;
import br.com.igrejabatistaimagem.usuarios.service.UsuarioService;
import br.com.igrejabatistaimagem.usuarios.repository.UsuarioRepository;

@SpringBootTest(properties = {
    "integracoes.n8n.token=teste-integracao-v1",
    "seguranca.admin.email=admin-inicial@example.test",
    "seguranca.admin.senha=Senha-Inicial-Ficticia-123!",
    "seguranca.cors.origens=http://localhost:4200",
    "integracoes.whatsapp.phone-number-id="
})
@AutoConfigureMockMvc
@Import(PostgreSqlTesteConfig.class)
class SegurancaERelatorioTests {
    @Autowired MockMvc mvc;
    @Autowired UsuarioService usuarios;
    @Autowired UsuarioRepository repositorio;
    @Autowired JwtEncoder jwt;
    @Autowired PasswordEncoder criptografia;
    static final String SENHA="Senha-Ficticia-123!";
    String admin, secretaria;
    String emailSecretaria;
    UUID secretariaId;
    @BeforeEach void preparar() throws Exception {
        emailSecretaria = UUID.randomUUID() + "@example.test";
        var inicial = repositorio.findByEmail("admin-inicial@example.test").orElseThrow();
        secretariaId = usuarios.cadastrar(new UsuarioRequest("Secretaria Teste", emailSecretaria, SENHA,
                PerfilUsuario.SECRETARIA), inicial.getId(), inicial.getVersaoToken()).id();
        admin = login(inicial.getEmail(), "Senha-Inicial-Ficticia-123!");
        secretaria = login(emailSecretaria);
    }
    String login(String email) throws Exception {
        return login(email, SENHA);
    }
    String login(String email, String senha) throws Exception {
        return JsonPath.read(enviarLogin(email, senha).andExpect(status().isOk())
            .andExpect(jsonPath("$.tokenType").value("Bearer"))
            .andExpect(jsonPath("$.expiresIn").value(3600))
            .andReturn().getResponse().getContentAsString(), "$.accessToken");
    }
    private ResultActions enviarLogin(String email, String senha) throws Exception {
        return mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
            .content("""
                    {"email":"%s","senha":"%s"}
                    """.formatted(email, senha)));
    }
    @Test
    void deveCriarAdministradorInicialComSenhaCriptografada() throws Exception {
        String email = "admin-inicial@example.test";
        String senha = "Senha-Inicial-Ficticia-123!";
        var usuario = repositorio.findByEmail(email).orElseThrow();
        assertThat(usuario.isAtivo()).isTrue();
        assertThat(usuario.getPerfil()).isEqualTo(PerfilUsuario.ADMIN);
        assertThat(usuario.getSenhaHash()).isNotEqualTo(senha);
        assertThat(criptografia.matches(senha, usuario.getSenhaHash())).isTrue();

        mvc.perform(get("/api/v1/usuarios").header(HttpHeaders.AUTHORIZATION, "Bearer " + login(email, senha)))
            .andExpect(status().isOk());
    }

    @Test
    void deveImpedirCadastroDeAdminPelaApiParaTodosOsPerfis() throws Exception {
        String email = UUID.randomUUID() + "@example.test";
        String requisicao = """
            {"nome":"Nova Conta Administrativa","email":"%s","senha":"%s","perfil":"ADMIN"}
            """.formatted(email, SENHA);
        var inicial = repositorio.findByEmail("admin-inicial@example.test").orElseThrow();
        String emailUsuario = UUID.randomUUID() + "@example.test";
        usuarios.cadastrar(new UsuarioRequest("Usuário Teste", emailUsuario, SENHA, PerfilUsuario.USUARIO),
                inicial.getId(), inicial.getVersaoToken());
        String usuario = login(emailUsuario);

        for (String token : List.of(admin, secretaria, usuario)) {
            mvc.perform(post("/api/v1/usuarios").header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                    .contentType(MediaType.APPLICATION_JSON).content(requisicao))
                .andExpect(status().isForbidden());
        }
        assertThat(repositorio.findByEmail(email)).isEmpty();
        assertThat(repositorio.findAll()).filteredOn(conta -> conta.getPerfil() == PerfilUsuario.ADMIN)
                .singleElement().satisfies(conta -> assertThat(conta.getId()).isEqualTo(inicial.getId()));
    }

    @Test
    void deveRecusarTokensVencidosOuComClaimsInvalidas() throws Exception {
        Instant agora = Instant.now();
        var expirado = JwtClaimsSet.builder().issuer(SegurancaConfig.EMISSOR).subject(secretariaId.toString())
            .issuedAt(agora.minusSeconds(4000)).expiresAt(agora.minusSeconds(400)).claim("ver", 0).build();
        var semExpiracao = JwtClaimsSet.builder().issuer(SegurancaConfig.EMISSOR).subject(secretariaId.toString())
            .issuedAt(agora).claim("ver", 0).build();
        var semSujeito = JwtClaimsSet.builder().issuer(SegurancaConfig.EMISSOR)
            .issuedAt(agora).expiresAt(agora.plusSeconds(3600)).claim("ver", 0).build();
        var versaoInvalida = JwtClaimsSet.builder().issuer(SegurancaConfig.EMISSOR).subject(secretariaId.toString())
            .issuedAt(agora).expiresAt(agora.plusSeconds(3600)).claim("ver", "0").build();

        for (var claims : List.of(expirado, semExpiracao, semSujeito, versaoInvalida)) {
            String token = jwt.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
            mvc.perform(get("/api/v1/auth/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isUnauthorized());
        }
    }

    @Test
    void deveTrocarSenhaERevogarTokenAnterior() throws Exception {
        String novaSenha = "Senha-Alterada-Ficticia-123!";
        mvc.perform(patch("/api/v1/auth/senha").header(HttpHeaders.AUTHORIZATION, "Bearer " + secretaria)
                .contentType(MediaType.APPLICATION_JSON).content("""
                    {"atual":"%s","nova":"%s"}
                    """.formatted(SENHA, novaSenha)))
            .andExpect(status().isNoContent());

        enviarLogin(emailSecretaria, SENHA).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/auth/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + secretaria))
            .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/auth/me")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + login(emailSecretaria, novaSenha)))
            .andExpect(status().isOk());
    }

    @Test
    void deveAceitarCorsSomenteDaOrigemConfigurada() throws Exception {
        mvc.perform(options("/api/v1/auth/me")
                .header(HttpHeaders.ORIGIN, "http://localhost:4200")
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET")
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "Authorization"))
            .andExpect(status().isOk())
            .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "http://localhost:4200"));
        mvc.perform(options("/api/v1/auth/me")
                .header(HttpHeaders.ORIGIN, "https://outro-site.example.test")
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET"))
            .andExpect(status().isForbidden())
            .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
    }
    @Test void deveProtegerDadosEDistinguirPerfis() throws Exception {
        mvc.perform(get("/api/v1/atendimentos")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/formularios/origens")).andExpect(status().isOk());
        mvc.perform(get("/api/v1/usuarios").header("Authorization","Bearer "+secretaria)).andExpect(status().isOk());
        mvc.perform(get("/api/v1/usuarios").header("Authorization","Bearer "+admin)).andExpect(status().isOk());
        mvc.perform(get("/api/v1/auth/me").header("Authorization","Bearer "+secretaria)).andExpect(status().isOk())
            .andExpect(jsonPath("$.perfil").value("SECRETARIA")).andExpect(jsonPath("$.senhaHash").doesNotExist());
        mvc.perform(post("/api/v1/integracoes/n8n/primeiro-disparo/reservas").contentType(MediaType.APPLICATION_JSON).content("{}"))
            .andExpect(status().isUnauthorized());
    }

    @Test
    void deveAutenticarIntegracaoWhatsappExclusivamenteComTokenDoN8n() throws Exception {
        String rota = "/api/v1/integracoes/n8n/whatsapp/eventos";
        String evento = """
            {"metaMessageId":"wamid.%s","status":"sent","timestamp":"%d"}
            """.formatted(UUID.randomUUID(), Instant.now().getEpochSecond());

        mvc.perform(post(rota).header(HttpHeaders.AUTHORIZATION, "Bearer " + admin)
                .contentType(MediaType.APPLICATION_JSON).content(evento))
            .andExpect(status().isUnauthorized());
        mvc.perform(post(rota).header(HttpHeaders.AUTHORIZATION, "Bearer " + admin)
                .header("X-Integracao-Token", "token-incorreto")
                .contentType(MediaType.APPLICATION_JSON).content(evento))
            .andExpect(status().isUnauthorized());
        mvc.perform(post(rota).header("X-Integracao-Token", "teste-integracao-v1")
                .contentType(MediaType.APPLICATION_JSON).content(evento))
            .andExpect(status().isNoContent());
        mvc.perform(post(rota).header("X-Integracao-Token", "teste-integracao-v1")
                .header(HttpHeaders.AUTHORIZATION, "Bearer invalido")
                .contentType(MediaType.APPLICATION_JSON).content(evento))
            .andExpect(status().isNoContent());
    }

    @Test
    void deveProtegerRotasAdministrativasDeOrigensEFormulariosLegados() throws Exception {
        UUID idInexistente = UUID.randomUUID();
        mvc.perform(get("/api/v1/formularios/origens/administracao"))
            .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/formularios/origens/administracao")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + secretaria))
            .andExpect(status().isOk());
        mvc.perform(get("/api/v1/formularios/sem-origem"))
            .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/formularios/sem-origem")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + secretaria))
            .andExpect(status().isOk());
        mvc.perform(get("/api/v1/contatos"))
            .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/contatos")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + secretaria))
            .andExpect(status().isOk());
        mvc.perform(get("/api/v1/relatorios/resumo"))
            .andExpect(status().isUnauthorized());
        mvc.perform(patch("/api/v1/formularios/{id}/origem", UUID.randomUUID())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"origemId\":\"%s\"}".formatted(UUID.randomUUID())))
            .andExpect(status().isUnauthorized());
        mvc.perform(patch("/api/v1/formularios/{id}/corrigir", idInexistente))
            .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/formularios/{id}/reprocessar", idInexistente))
            .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/contatos/{id}/atendimentos", idInexistente))
            .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/contatos/{id}/primeiro-disparo/tentativas", idInexistente))
            .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/atendimentos/{id}/iniciar-manualmente", idInexistente))
            .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/atendimentos/{id}/primeiro-disparo/nova-tentativa", idInexistente))
            .andExpect(status().isUnauthorized());

        var adminInicial = repositorio.findByEmail("admin-inicial@example.test").orElseThrow();
        String emailUsuario = UUID.randomUUID() + "@example.test";
        usuarios.cadastrar(new UsuarioRequest("Usuário Teste", emailUsuario, SENHA, PerfilUsuario.USUARIO),
                adminInicial.getId(), adminInicial.getVersaoToken());
        String usuario = login(emailUsuario);
        mvc.perform(patch("/api/v1/formularios/{id}/corrigir", idInexistente)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + usuario))
            .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/formularios/{id}/reprocessar", idInexistente)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + usuario))
            .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/contatos/{id}/atendimentos", idInexistente)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + usuario))
            .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/contatos/{id}/primeiro-disparo/tentativas", idInexistente)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + usuario))
            .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/atendimentos/{id}/iniciar-manualmente", idInexistente)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + usuario))
            .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/atendimentos/{id}/primeiro-disparo/nova-tentativa", idInexistente)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + usuario))
            .andExpect(status().isForbidden());
    }

    @Test void formularioPublicoNaoExigeLoginMasExigeOrigem() throws Exception {
        mvc.perform(post("/api/v1/formularios").contentType(MediaType.APPLICATION_JSON)
            .content("{\"nome\":\"Pessoa Teste\",\"telefone\":\"+5511961234567\"}"))
            .andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/formularios")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/formularios/origens").contentType(MediaType.APPLICATION_JSON)
            .content("{\"nome\":\"Evento Teste\",\"tipo\":\"EVENTO\"}"))
            .andExpect(status().isUnauthorized());
    }
    @Test void deveInvalidarTokenDeUsuarioDesativado() throws Exception {
        mvc.perform(patch("/api/v1/usuarios/{id}/ativo",secretariaId).header("Authorization","Bearer "+admin)
            .contentType(MediaType.APPLICATION_JSON).content("{\"ativo\":false}")).andExpect(status().isOk());
        mvc.perform(get("/api/v1/auth/me").header("Authorization","Bearer "+secretaria)).andExpect(status().isUnauthorized());
        enviarLogin(emailSecretaria, SENHA).andExpect(status().isUnauthorized());
        mvc.perform(patch("/api/v1/usuarios/{id}/ativo", secretariaId).header(HttpHeaders.AUTHORIZATION, "Bearer " + admin)
                .contentType(MediaType.APPLICATION_JSON).content("{\"ativo\":true}")).andExpect(status().isOk());
        mvc.perform(get("/api/v1/auth/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + secretaria))
            .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/auth/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + login(emailSecretaria)))
            .andExpect(status().isOk());
    }
    @Test
    void protocoloPublicoDeveProtegerDadosDaTriagem() throws Exception {
        String origemId = JsonPath.read(mvc.perform(get("/api/v1/formularios/origens"))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$[0].id");
        String dados = """
            {"nome":"%s","telefone":"+5511963456789","origemId":"%s","tipoDecisao":"CONVERSAO"}
            """;

        mvc.perform(post("/api/v1/formularios").contentType(MediaType.APPLICATION_JSON)
                .content(dados.formatted("Pessoa Teste", origemId)))
            .andExpect(status().isCreated());
        var resposta = mvc.perform(post("/api/v1/formularios").contentType(MediaType.APPLICATION_JSON)
                .content(dados.formatted("Outro Nome", origemId)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.id").isString())
            .andExpect(jsonPath("$.dadosOriginais").doesNotExist())
            .andExpect(jsonPath("$.statusTriagem").doesNotExist())
            .andExpect(jsonPath("$.contatoId").doesNotExist())
            .andExpect(header().exists(HttpHeaders.LOCATION))
            .andReturn();
        URI localizacao = URI.create(resposta.getResponse().getHeader(HttpHeaders.LOCATION));
        mvc.perform(get(localizacao)).andExpect(status().isUnauthorized());
        mvc.perform(get(localizacao).header(HttpHeaders.AUTHORIZATION, "Bearer " + secretaria))
            .andExpect(status().isOk()).andExpect(jsonPath("$.statusTriagem").value("TELEFONE_EM_USO"));
    }
    @Test void deveRelatarOrigemEImpedirNovosFormulariosDeOrigemInativa() throws Exception {
        String id=JsonPath.read(mvc.perform(post("/api/v1/formularios/origens").header("Authorization","Bearer "+secretaria)
            .contentType(MediaType.APPLICATION_JSON).content("""
            {"nome":"Balcão %s","tipo":"BALCAO_CONEXAO"}
            """.formatted(UUID.randomUUID()))).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(),"$.id");
        String formulario="""
            {"nome":"Pessoa Teste","telefone":"+5511961234567","origemId":"%s","tipoDecisao":"CONVERSAO"}
            """.formatted(id);
        mvc.perform(post("/api/v1/formularios").contentType(MediaType.APPLICATION_JSON).content(formulario)).andExpect(status().isCreated());
        mvc.perform(get("/api/v1/relatorios/resumo").param("origemId",id).header("Authorization","Bearer "+secretaria))
            .andExpect(status().isOk()).andExpect(jsonPath("$.formularios").value(1)).andExpect(jsonPath("$.decisoes[0].chave").value("CONVERSAO"));
        mvc.perform(patch("/api/v1/formularios/origens/{id}/ativa",id).header("Authorization","Bearer "+secretaria)
            .contentType(MediaType.APPLICATION_JSON).content("{\"ativa\":false}")).andExpect(status().isOk());
        mvc.perform(post("/api/v1/formularios").contentType(MediaType.APPLICATION_JSON).content(formulario)).andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/relatorios/resumo").param("origemId",id).header("Authorization","Bearer "+secretaria))
            .andExpect(status().isOk()).andExpect(jsonPath("$.formularios").value(1));
    }
}
