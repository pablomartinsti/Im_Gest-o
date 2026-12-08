package br.com.igrejabatistaimagem.consolidacao.exception;

public class OrigemFormularioDuplicadaException extends RuntimeException {

    public OrigemFormularioDuplicadaException() {
        super("Já existe uma origem com esse nome e tipo.");
    }
}
