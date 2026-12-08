package br.com.igrejabatistaimagem.usuarios.controller;

import java.util.UUID;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import br.com.igrejabatistaimagem.config.SegurancaConfig;
import br.com.igrejabatistaimagem.usuarios.dto.request.LoginRequest;
import br.com.igrejabatistaimagem.usuarios.dto.request.SenhaRequest;
import br.com.igrejabatistaimagem.usuarios.dto.response.TokenResponse;
import br.com.igrejabatistaimagem.usuarios.dto.response.UsuarioResponse;
import br.com.igrejabatistaimagem.usuarios.service.UsuarioService;

@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {

    private final UsuarioService usuarios;

    @PostMapping("/login")
    public TokenResponse login(@Valid @RequestBody LoginRequest requisicao) {
        return usuarios.login(requisicao);
    }

    @GetMapping("/me")
    public UsuarioResponse me(Authentication autenticacao) {
        return usuarios.buscar(UUID.fromString(autenticacao.getName()));
    }

    @PatchMapping("/senha")
    public ResponseEntity<Void> senha(@Valid @RequestBody SenhaRequest requisicao,
            @AuthenticationPrincipal Jwt token) {
        Number versao = token.getClaim(SegurancaConfig.CLAIM_VERSAO_TOKEN);
        usuarios.trocarSenha(UUID.fromString(token.getSubject()), requisicao.atual(), requisicao.nova(), versao.longValue());
        return ResponseEntity.noContent().build();
    }
}
