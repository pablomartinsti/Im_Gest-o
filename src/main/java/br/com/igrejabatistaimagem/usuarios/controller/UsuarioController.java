package br.com.igrejabatistaimagem.usuarios.controller;

import java.net.URI;
import java.util.UUID;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PagedModel;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import br.com.igrejabatistaimagem.config.SegurancaConfig;
import br.com.igrejabatistaimagem.usuarios.dto.request.AtivoRequest;
import br.com.igrejabatistaimagem.usuarios.dto.request.UsuarioRequest;
import br.com.igrejabatistaimagem.usuarios.dto.response.UsuarioResponse;
import br.com.igrejabatistaimagem.usuarios.service.UsuarioService;

@RestController
@RequestMapping("/api/v1/usuarios")
@RequiredArgsConstructor
public class UsuarioController {

    private final UsuarioService usuarios;

    @PostMapping
    public ResponseEntity<UsuarioResponse> cadastrar(@Valid @RequestBody UsuarioRequest requisicao,
            @AuthenticationPrincipal Jwt token) {
        Number versao = token.getClaim(SegurancaConfig.CLAIM_VERSAO_TOKEN);
        var usuario = usuarios.cadastrar(requisicao, UUID.fromString(token.getSubject()), versao.longValue());
        return ResponseEntity.created(URI.create("/api/v1/usuarios/" + usuario.id())).body(usuario);
    }

    @GetMapping
    public PagedModel<UsuarioResponse> listar(Pageable pagina) {
        return new PagedModel<>(usuarios.listar(pagina));
    }

    @GetMapping("/{id}")
    public UsuarioResponse buscar(@PathVariable UUID id) {
        return usuarios.buscar(id);
    }

    @PatchMapping("/{id}/ativo")
    public UsuarioResponse alterar(@PathVariable UUID id, @Valid @RequestBody AtivoRequest requisicao,
            @AuthenticationPrincipal Jwt token) {
        Number versao = token.getClaim(SegurancaConfig.CLAIM_VERSAO_TOKEN);
        return usuarios.alterarAtivo(id, requisicao.ativo(), UUID.fromString(token.getSubject()), versao.longValue());
    }
}
