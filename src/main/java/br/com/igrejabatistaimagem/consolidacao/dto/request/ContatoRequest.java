package br.com.igrejabatistaimagem.consolidacao.dto.request;

import jakarta.validation.constraints.NotBlank;

public record ContatoRequest(
        @NotBlank(message = "O nome é obrigatório.") String nome,
        @NotBlank(message = "O telefone é obrigatório.") String telefone,
        Boolean autorizacaoContato) {
}
