package br.com.igrejabatistaimagem.consolidacao.dto.response;

import java.time.Instant;
import java.util.UUID;

import br.com.igrejabatistaimagem.consolidacao.enums.StatusAtendimento;
import br.com.igrejabatistaimagem.consolidacao.enums.StatusPrimeiroEnvio;

public record AtendimentoResponse(
        UUID id,
        UUID contatoId,
        String nome,
        String telefone,
        StatusAtendimento status,
        StatusPrimeiroEnvio statusPrimeiroEnvio,
        String descricaoFalhaSimplificada,
        String orientacaoFalha,
        Instant criadoEm,
        Instant atualizadoEm,
        Instant aceitoEm,
        Instant primeiroEnvioEm,
        Instant primeiraEntregaEm,
        Instant primeiraLeituraEm,
        Instant primeiraRespostaEm,
        Instant encerradoEm, String motivoFinalizacao,
        boolean iniciadoManualmente, Instant iniciadoManualmenteEm, UUID iniciadoManualmentePor,
        boolean permiteNovoDisparo
) {
}