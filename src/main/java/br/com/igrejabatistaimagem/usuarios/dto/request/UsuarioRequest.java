package br.com.igrejabatistaimagem.usuarios.dto.request;

import jakarta.validation.constraints.*;
import br.com.igrejabatistaimagem.usuarios.enums.PerfilUsuario;
public record UsuarioRequest(@NotBlank @Size(max=150) String nome,
        @NotBlank @Email @Size(max=254) String email,
        @NotBlank @Size(min=8,max=72) String senha, @NotNull PerfilUsuario perfil) {}
