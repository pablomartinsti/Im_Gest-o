package br.com.igrejabatistaimagem.consolidacao.exception;

public class TelefoneEmUsoException extends RuntimeException {

    public TelefoneEmUsoException() {
        super("O telefone já está cadastrado para outro contato.");
    }
}
