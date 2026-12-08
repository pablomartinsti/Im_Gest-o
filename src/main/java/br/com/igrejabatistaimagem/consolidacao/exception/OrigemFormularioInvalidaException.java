package br.com.igrejabatistaimagem.consolidacao.exception;

public class OrigemFormularioInvalidaException extends RuntimeException {

    public OrigemFormularioInvalidaException() {
        super("Selecione uma origem cadastrada.");
    }
}
