package br.com.igrejabatistaimagem.consolidacao.dto.response;

import java.time.Instant;
import java.util.UUID;

public record ContatoResponse(
        UUID id,
        String nome,
        String telefone,
        Short idade,
        String bairro,
        boolean autorizacaoContato,
        br.com.igrejabatistaimagem.consolidacao.enums.OrigemCadastroContato origemCadastro,
        Instant criadoEm,
        Instant atualizadoEm) {

    public ContatoResponse(UUID id, String nome, String telefone, Short idade, String bairro,
            Instant criadoEm, Instant atualizadoEm) {
        this(id, nome, telefone, idade, bairro, false,
                br.com.igrejabatistaimagem.consolidacao.enums.OrigemCadastroContato.MANUAL,
                criadoEm, atualizadoEm);
    }
}
