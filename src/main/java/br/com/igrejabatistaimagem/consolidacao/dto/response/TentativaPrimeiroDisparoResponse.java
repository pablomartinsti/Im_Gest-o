package br.com.igrejabatistaimagem.consolidacao.dto.response;

import java.time.Instant;
import java.util.UUID;

import br.com.igrejabatistaimagem.consolidacao.enums.StatusPrimeiroEnvio;

public record TentativaPrimeiroDisparoResponse(
        UUID id,
        UUID atendimentoId,
        StatusPrimeiroEnvio status,
        String descricaoFalhaSimplificada,
        String orientacaoFalha,
        boolean permiteNovoDisparo,
        Instant iniciadoEm,
        Instant concluidoEm,
        Instant falhouEm) {
}
