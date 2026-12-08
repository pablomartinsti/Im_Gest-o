package br.com.igrejabatistaimagem.usuarios.service;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;

import lombok.RequiredArgsConstructor;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import br.com.igrejabatistaimagem.config.SegurancaConfig;
import br.com.igrejabatistaimagem.usuarios.dto.request.LoginRequest;
import br.com.igrejabatistaimagem.usuarios.dto.request.UsuarioRequest;
import br.com.igrejabatistaimagem.usuarios.dto.response.TokenResponse;
import br.com.igrejabatistaimagem.usuarios.dto.response.UsuarioResponse;
import br.com.igrejabatistaimagem.usuarios.entity.Usuario;
import br.com.igrejabatistaimagem.usuarios.enums.PerfilUsuario;
import br.com.igrejabatistaimagem.usuarios.repository.UsuarioRepository;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class UsuarioService {
    private final UsuarioRepository usuarios;
    private final PasswordEncoder senhas;
    private final JwtEncoder jwt;

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public UsuarioResponse cadastrar(UsuarioRequest requisicao, UUID solicitanteId, long versaoToken) {
        var solicitante = usuarios.buscarParaAtualizar(solicitanteId)
                .orElseThrow(UsuarioService::credencialInvalida);
        validarSessao(solicitante, versaoToken);
        autorizarGerenciamento(solicitante.getPerfil(), requisicao.perfil());
        return salvar(requisicao);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void criarAdministradorInicial(String email, String senha) {
        if (usuarios.existsByPerfil(PerfilUsuario.ADMIN)) {
            return;
        }
        if (senha.isBlank() || email.length() > 254 || !email.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+")) {
            throw new IllegalStateException("Configure ADMIN_EMAIL e ADMIN_PASSWORD para criar o administrador inicial.");
        }
        validarSenha(senha);
        int inseridos = usuarios.inserirAdministradorInicial(email(email), senhas.encode(senha));
        // O conflito pode ser com outra inicialização ou com o e-mail de uma conta comum.
        if (inseridos == 0 && !usuarios.existsByPerfil(PerfilUsuario.ADMIN)) {
            throw new IllegalStateException("ADMIN_EMAIL já está em uso por outra conta.");
        }
    }

    private UsuarioResponse salvar(UsuarioRequest requisicao) {
        validarSenha(requisicao.senha());
        try {
            var usuario = new Usuario(requisicao.nome().strip(), email(requisicao.email()),
                    senhas.encode(requisicao.senha()), requisicao.perfil());
            return UsuarioResponse.de(usuarios.saveAndFlush(usuario));
        } catch (DataIntegrityViolationException excecao) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Email já cadastrado.");
        }
    }

    public Page<UsuarioResponse> listar(Pageable pagina) { return usuarios.findAll(pagina).map(UsuarioResponse::de); }
    public UsuarioResponse buscar(UUID id) { return UsuarioResponse.de(usuarios.findById(id).orElseThrow(this::naoEncontrado)); }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public UsuarioResponse alterarAtivo(UUID id, boolean ativo, UUID solicitanteId, long versaoToken) {
        var contas = usuarios.buscarParaGestao(solicitanteId, id);
        var solicitante = contas.stream()
                .filter(conta -> conta.getId().equals(solicitanteId))
                .findFirst()
                .orElseThrow(UsuarioService::credencialInvalida);
        validarSessao(solicitante, versaoToken);

        var usuario = contas.stream().filter(conta -> conta.getId().equals(id)).findFirst()
                .orElseThrow(this::naoEncontrado);
        if (!ativo && id.equals(solicitanteId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Não desative sua própria conta.");
        }
        autorizarGerenciamento(solicitante.getPerfil(), usuario.getPerfil());
        usuario.alterarAtivo(ativo);
        return UsuarioResponse.de(usuario);
    }

    private static void validarSessao(Usuario usuario, long versaoToken) {
        if (!usuario.isAtivo() || usuario.getVersaoToken() != versaoToken) {
            throw credencialInvalida();
        }
    }

    private static void autorizarGerenciamento(PerfilUsuario solicitante, PerfilUsuario gerenciado) {
        if (gerenciado == PerfilUsuario.ADMIN
                || (solicitante != PerfilUsuario.ADMIN && solicitante != PerfilUsuario.SECRETARIA)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Sem permissão para gerenciar este perfil.");
        }
    }

    @Transactional
    public void trocarSenha(UUID id, String atual, String nova, long versaoToken) {
        validarSenha(nova);
        var u = usuarios.buscarParaAtualizar(id).orElseThrow(this::naoEncontrado);
        validarSessao(u, versaoToken);
        if (atual.getBytes(StandardCharsets.UTF_8).length > 72 || !senhas.matches(atual, u.getSenhaHash())) throw credencialInvalida();
        u.trocarSenha(senhas.encode(nova));
    }
    public TokenResponse login(LoginRequest r) {
        if (r.senha().getBytes(StandardCharsets.UTF_8).length > 72) throw credencialInvalida();
        var u = usuarios.findByEmail(email(r.email())).orElse(null);
        if (u == null) {
            // Executa BCrypt também para usuário inexistente, reduzindo diferença de tempo.
            senhas.matches(r.senha(), "$2a$12$R9h/cIPz0gi.URNNX3kh2OPST9/PgBkqquzi.Ss7KIUgO2t0jWMUW");
            throw credencialInvalida();
        }
        if (!senhas.matches(r.senha(), u.getSenhaHash()) || !u.isAtivo()) throw credencialInvalida();
        Instant agora = Instant.now();
        var claims = JwtClaimsSet.builder().issuer(SegurancaConfig.EMISSOR).subject(u.getId().toString())
                .issuedAt(agora).expiresAt(agora.plusSeconds(3600)).id(UUID.randomUUID().toString())
                .claim(SegurancaConfig.CLAIM_VERSAO_TOKEN, u.getVersaoToken()).build();
        var token = jwt.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims));
        return new TokenResponse(token.getTokenValue(), "Bearer", 3600, UsuarioResponse.de(u));
    }
    private static String email(String email) { return email.strip().toLowerCase(Locale.ROOT); }
    private static void validarSenha(String senha) {
        if (senha.isBlank() || senha.length() < 8 || senha.getBytes(StandardCharsets.UTF_8).length > 72)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Senha deve ter ao menos 8 caracteres e no máximo 72 bytes UTF-8.");
    }
    private ResponseStatusException naoEncontrado() { return new ResponseStatusException(HttpStatus.NOT_FOUND, "Usuário não encontrado."); }
    private static ResponseStatusException credencialInvalida() { return new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Credenciais inválidas."); }
}
