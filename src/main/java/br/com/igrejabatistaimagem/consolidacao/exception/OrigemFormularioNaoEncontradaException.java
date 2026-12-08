package br.com.igrejabatistaimagem.consolidacao.exception;

public class OrigemFormularioNaoEncontradaException extends RuntimeException {

    public OrigemFormularioNaoEncontradaException() {
        super("A origem do formulário não foi encontrada.");
    }
}
