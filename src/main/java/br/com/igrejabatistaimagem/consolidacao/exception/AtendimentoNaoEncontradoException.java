package br.com.igrejabatistaimagem.consolidacao.exception;

public class AtendimentoNaoEncontradoException extends RuntimeException {

    public AtendimentoNaoEncontradoException() {
        super("O atendimento solicitado não foi encontrado.");
    }
}
