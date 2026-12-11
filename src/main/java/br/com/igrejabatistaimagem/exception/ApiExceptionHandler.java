package br.com.igrejabatistaimagem.exception;

import java.util.LinkedHashMap;
import java.util.Map;

import lombok.extern.slf4j.Slf4j;

import org.springframework.beans.TypeMismatchException;
import org.springframework.data.core.PropertyReferenceException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import br.com.igrejabatistaimagem.consolidacao.exception.ArquivoFormularioInvalidoException;
import br.com.igrejabatistaimagem.consolidacao.exception.AtendimentoConflitanteException;
import br.com.igrejabatistaimagem.consolidacao.exception.AtendimentoNaoEncontradoException;
import br.com.igrejabatistaimagem.consolidacao.exception.ContatoNaoEncontradoException;
import br.com.igrejabatistaimagem.consolidacao.exception.FormularioNaoEncontradoException;
import br.com.igrejabatistaimagem.consolidacao.exception.OrigemFormularioDuplicadaException;
import br.com.igrejabatistaimagem.consolidacao.exception.OrigemFormularioInvalidaException;
import br.com.igrejabatistaimagem.consolidacao.exception.OrigemFormularioNaoEncontradaException;
import br.com.igrejabatistaimagem.consolidacao.exception.ReservaNaoEncontradaException;
import br.com.igrejabatistaimagem.consolidacao.exception.TelefoneEmUsoException;
import br.com.igrejabatistaimagem.consolidacao.exception.TelefoneInvalidoException;

@RestControllerAdvice
@Slf4j
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    @ExceptionHandler(ContatoNaoEncontradoException.class)
    public ProblemDetail tratarContatoNaoEncontrado(ContatoNaoEncontradoException excecao) {
        return criarProblema(HttpStatus.NOT_FOUND, "Contato não encontrado", excecao.getMessage());
    }

    @ExceptionHandler(TelefoneInvalidoException.class)
    public ProblemDetail tratarTelefoneInvalido(TelefoneInvalidoException excecao) {
        return criarProblema(HttpStatus.BAD_REQUEST, "Telefone inválido", excecao.getMessage());
    }

    @ExceptionHandler(TelefoneEmUsoException.class)
    public ProblemDetail tratarTelefoneEmUso(TelefoneEmUsoException excecao) {
        return criarProblema(HttpStatus.CONFLICT, "Telefone em uso", excecao.getMessage());
    }

    @ExceptionHandler(ArquivoFormularioInvalidoException.class)
    public ProblemDetail tratarArquivoFormularioInvalido(ArquivoFormularioInvalidoException excecao) {
        return criarProblema(HttpStatus.BAD_REQUEST, "Arquivo inválido", excecao.getMessage());
    }

    @ExceptionHandler(FormularioNaoEncontradoException.class)
    public ProblemDetail tratarFormularioNaoEncontrado(FormularioNaoEncontradoException excecao) {
        return criarProblema(HttpStatus.NOT_FOUND, "Formulário não encontrado", excecao.getMessage());
    }

    @ExceptionHandler(OrigemFormularioInvalidaException.class)
    public ProblemDetail tratarOrigemFormularioInvalida(OrigemFormularioInvalidaException excecao) {
        return criarProblema(HttpStatus.BAD_REQUEST, "Origem inválida", excecao.getMessage());
    }

    @ExceptionHandler(OrigemFormularioNaoEncontradaException.class)
    public ProblemDetail tratarOrigemFormularioNaoEncontrada(OrigemFormularioNaoEncontradaException excecao) {
        return criarProblema(HttpStatus.NOT_FOUND, "Origem não encontrada", excecao.getMessage());
    }

    @ExceptionHandler(OrigemFormularioDuplicadaException.class)
    public ProblemDetail tratarOrigemFormularioDuplicada(OrigemFormularioDuplicadaException excecao) {
        return criarProblema(HttpStatus.CONFLICT, "Origem já cadastrada", excecao.getMessage());
    }

    @ExceptionHandler(AtendimentoNaoEncontradoException.class)
    public ProblemDetail tratarAtendimentoNaoEncontrado(AtendimentoNaoEncontradoException excecao) {
        return criarProblema(HttpStatus.NOT_FOUND, "Atendimento não encontrado", excecao.getMessage());
    }

    @ExceptionHandler(ReservaNaoEncontradaException.class)
    public ProblemDetail tratarReservaNaoEncontrada(ReservaNaoEncontradaException excecao) {
        return criarProblema(HttpStatus.NOT_FOUND, "Reserva não encontrada", excecao.getMessage());
    }

    @ExceptionHandler(AtendimentoConflitanteException.class)
    public ProblemDetail tratarAtendimentoConflitante(AtendimentoConflitanteException excecao) {
        return criarProblema(HttpStatus.CONFLICT, "Conflito no atendimento", excecao.getMessage());
    }

    @ExceptionHandler(PropertyReferenceException.class)
    public ProblemDetail tratarParametroInvalido() {
        return criarProblema(HttpStatus.BAD_REQUEST, "Parâmetro inválido", "Confira os parâmetros informados.");
    }

    @ExceptionHandler(org.springframework.dao.InvalidDataAccessApiUsageException.class)
    public ProblemDetail tratarUsoInvalidoDados() {
        return criarProblema(HttpStatus.BAD_REQUEST, "Parâmetro inválido", "Confira os parâmetros informados.");
    }

    @ExceptionHandler(org.springframework.web.server.ResponseStatusException.class)
    public ProblemDetail tratarStatus(org.springframework.web.server.ResponseStatusException ex) {
        return criarProblema(ex.getStatusCode(), "Solicitação rejeitada", ex.getReason());
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Object> tratarFalhaInterna(Exception excecao, WebRequest requisicao) {
        return handleExceptionInternal(excecao, null, HttpHeaders.EMPTY, HttpStatus.INTERNAL_SERVER_ERROR, requisicao);
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException excecao, HttpHeaders cabecalhos,
            HttpStatusCode status, WebRequest requisicao) {
        Map<String, String> erros = new LinkedHashMap<>();
        excecao.getBindingResult().getFieldErrors().forEach(
                erro -> erros.putIfAbsent(erro.getField(), erro.getDefaultMessage()));

        ProblemDetail problema = criarProblema(status, "Dados inválidos", "Confira os campos informados.");
        problema.setProperty("erros", erros);
        return handleExceptionInternal(excecao, problema, cabecalhos, status, requisicao);
    }

    @Override
    protected ResponseEntity<Object> handleHttpMessageNotReadable(
            HttpMessageNotReadableException excecao, HttpHeaders cabecalhos,
            HttpStatusCode status, WebRequest requisicao) {
        ProblemDetail problema = criarProblema(status, "Corpo inválido",
                "Confira a estrutura do JSON e os tipos dos campos.");
        return handleExceptionInternal(excecao, problema, cabecalhos, status, requisicao);
    }

    @Override
    protected ResponseEntity<Object> handleTypeMismatch(
            TypeMismatchException excecao, HttpHeaders cabecalhos, HttpStatusCode status, WebRequest requisicao) {
        return handleExceptionInternal(excecao, tratarParametroInvalido(), cabecalhos, status, requisicao);
    }

    @Override
    protected ResponseEntity<Object> handleMissingServletRequestParameter(
            MissingServletRequestParameterException excecao, HttpHeaders cabecalhos,
            HttpStatusCode status, WebRequest requisicao) {
        return handleExceptionInternal(excecao, tratarParametroInvalido(), cabecalhos, status, requisicao);
    }

    @Override
    protected ResponseEntity<Object> handleExceptionInternal(
            Exception excecao, Object corpo, HttpHeaders cabecalhos, HttpStatusCode status, WebRequest requisicao) {
        if (status.is5xxServerError()) {
            log.error("Falha interna do tipo {} ao processar a solicitação.", excecao.getClass().getName());
            corpo = criarProblema(status, "Erro interno", "Ocorreu um erro interno ao processar a solicitação.");
        } else if (corpo == null) {
            corpo = switch (status.value()) {
                case 404 -> criarProblema(status, "Recurso não encontrado",
                        "O endereço solicitado não está disponível.");
                case 405 -> criarProblema(status, "Método não permitido",
                        "O método HTTP informado não é aceito neste endereço.");
                case 415 -> criarProblema(status, "Tipo de conteúdo não aceito",
                        "Confira o tipo de conteúdo aceito para esta solicitação.");
                default -> null;
            };
        }
        return super.handleExceptionInternal(excecao, corpo, cabecalhos, status, requisicao);
    }

    private static ProblemDetail criarProblema(HttpStatusCode status, String titulo, String detalhe) {
        ProblemDetail problema = ProblemDetail.forStatusAndDetail(status, detalhe);
        problema.setTitle(titulo);
        return problema;
    }
}
