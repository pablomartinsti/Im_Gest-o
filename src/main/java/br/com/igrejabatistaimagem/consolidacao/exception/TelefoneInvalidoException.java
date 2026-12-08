package br.com.igrejabatistaimagem.consolidacao.exception;

public class TelefoneInvalidoException extends RuntimeException {

    public TelefoneInvalidoException() {
        super("O número de telefone informado é inválido.");
    }
}
