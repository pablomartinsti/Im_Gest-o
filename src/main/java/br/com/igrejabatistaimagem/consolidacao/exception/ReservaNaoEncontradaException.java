package br.com.igrejabatistaimagem.consolidacao.exception;

public class ReservaNaoEncontradaException extends RuntimeException {

    public ReservaNaoEncontradaException() {
        super("A reserva de disparo solicitada não foi encontrada.");
    }
}
