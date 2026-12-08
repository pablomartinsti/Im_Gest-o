package br.com.igrejabatistaimagem.consolidacao.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.PositiveOrZero;

public record ContatoRequest(
        @NotBlank(message = "O nome é obrigatório.") String nome,
        @NotBlank(message = "O telefone é obrigatório.") String telefone,
        @PositiveOrZero(message = "A idade deve ser maior ou igual a zero.") Short idade,
        String bairro,
        Boolean autorizacaoContato) {

    public ContatoRequest(String nome, String telefone, Short idade, String bairro) {
        this(nome, telefone, idade, bairro, null);
    }
}
