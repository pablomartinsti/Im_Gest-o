package br.com.igrejabatistaimagem.consolidacao.exception;

public class ContatoNaoEncontradoException extends RuntimeException {

    public ContatoNaoEncontradoException() {
        super("Contato não encontrado.");
    }
}
