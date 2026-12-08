package br.com.igrejabatistaimagem.usuarios.dto.response;


public record TokenResponse(String accessToken, String tokenType, long expiresIn, UsuarioResponse usuario) {
}
