package br.com.igrejabatistaimagem.consolidacao.dto.request;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record IniciarAtendimentoRequest(
        @NotNull @AssertTrue Boolean confirmado,
        @NotBlank @Size(max = 500) String motivo) {
}
