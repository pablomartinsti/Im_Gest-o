package br.com.igrejabatistaimagem.usuarios.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record SenhaRequest(
        @NotBlank @Size(max = 72) String atual,
        @NotBlank @Size(min = 8, max = 72) String nova) {
}
