package br.com.igrejabatistaimagem.usuarios.dto.request;

import jakarta.validation.constraints.NotNull;

public record AtivoRequest(@NotNull Boolean ativo) {
}
