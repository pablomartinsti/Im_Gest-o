package br.com.igrejabatistaimagem.consolidacao.dto.request;

import java.util.UUID;
import jakarta.validation.constraints.NotNull;

public record CorrigirOrigemRequest(@NotNull UUID origemId) {
}
