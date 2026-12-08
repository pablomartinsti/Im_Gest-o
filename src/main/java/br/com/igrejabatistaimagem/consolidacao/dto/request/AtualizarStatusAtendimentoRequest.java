package br.com.igrejabatistaimagem.consolidacao.dto.request;

import jakarta.validation.constraints.NotNull;

import br.com.igrejabatistaimagem.consolidacao.enums.StatusAtendimento;

public record AtualizarStatusAtendimentoRequest(
        @NotNull(message = "Informe o novo status do atendimento.") StatusAtendimento status,
        @jakarta.validation.constraints.Size(max = 500) String motivo) {
}
