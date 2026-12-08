package br.com.igrejabatistaimagem.consolidacao.dto.request;

import jakarta.validation.constraints.NotNull;

public record AtivaRequest(@NotNull Boolean ativa) {
}
