package br.com.igrejabatistaimagem.consolidacao.exception;

public class FormularioNaoEncontradoException extends RuntimeException {

    public FormularioNaoEncontradoException() {
        super("Formulário não encontrado.");
    }
}
