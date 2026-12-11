package br.com.igrejabatistaimagem.consolidacao.dto.response;

import java.time.Instant;
import java.util.UUID;

public record ContatoResponse(
        UUID id,
        String nome,
        String telefone,
        boolean autorizacaoContato,
        br.com.igrejabatistaimagem.consolidacao.enums.OrigemCadastroContato origemCadastro,
        Instant criadoEm,
        Instant atualizadoEm) {
}
