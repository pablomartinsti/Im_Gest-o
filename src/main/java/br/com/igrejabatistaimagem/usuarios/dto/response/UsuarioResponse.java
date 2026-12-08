package br.com.igrejabatistaimagem.usuarios.dto.response;

import java.util.UUID;
import java.time.Instant;
import br.com.igrejabatistaimagem.usuarios.entity.Usuario;
import br.com.igrejabatistaimagem.usuarios.enums.PerfilUsuario;
public record UsuarioResponse(UUID id, String nome, String email, PerfilUsuario perfil, boolean ativo, Instant criadoEm) {
    public static UsuarioResponse de(Usuario u) {
        return new UsuarioResponse(u.getId(), u.getNome(), u.getEmail(), u.getPerfil(), u.isAtivo(), u.getCriadoEm());
    }
}
