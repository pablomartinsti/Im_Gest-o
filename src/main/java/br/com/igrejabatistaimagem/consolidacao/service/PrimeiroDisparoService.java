package br.com.igrejabatistaimagem.consolidacao.service;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import lombok.RequiredArgsConstructor;

import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import br.com.igrejabatistaimagem.consolidacao.dto.request.ResultadoPrimeiroDisparoRequest;
import br.com.igrejabatistaimagem.consolidacao.dto.response.ReservaPrimeiroDisparoResponse;
import br.com.igrejabatistaimagem.consolidacao.entity.Atendimento;
import br.com.igrejabatistaimagem.consolidacao.entity.TentativaPrimeiroDisparo;
import br.com.igrejabatistaimagem.consolidacao.enums.StatusAtendimento;
import br.com.igrejabatistaimagem.consolidacao.enums.StatusPrimeiroEnvio;
import br.com.igrejabatistaimagem.consolidacao.enums.StatusTriagem;
import br.com.igrejabatistaimagem.consolidacao.exception.AtendimentoConflitanteException;
import br.com.igrejabatistaimagem.consolidacao.exception.ReservaNaoEncontradaException;
import br.com.igrejabatistaimagem.consolidacao.repository.AtendimentoRepository;
import br.com.igrejabatistaimagem.consolidacao.repository.FormularioRepository;
import br.com.igrejabatistaimagem.consolidacao.repository.ContatoRepository;
import br.com.igrejabatistaimagem.consolidacao.repository.TentativaPrimeiroDisparoRepository;

@Service
@RequiredArgsConstructor
public class PrimeiroDisparoService {

    private static final String META_ID_UNICO = "uq_atendimentos_meta_message_id";
    private static final String META_ID_TENTATIVA_UNICO = "tentativas_primeiro_disparo_meta_message_id_key";

    private final AtendimentoRepository atendimentos;
    private final EventoWhatsappService eventosWhatsapp;
    private final TentativaPrimeiroDisparoRepository tentativas;
    private final FormularioRepository formularios;
    private final ContatoRepository contatos;

    @Transactional
    public Optional<ReservaPrimeiroDisparoResponse> reservar(UUID contatoId) {
        UUID alvo = contatoId == null ? atendimentos.buscarProximoContatoElegivelParaAtualizar().orElse(null) : contatoId;
        if (alvo == null || contatos.buscarPorIdParaAtualizar(alvo).isEmpty()) return Optional.empty();
        return atendimentos.buscarPorContatoParaAtualizar(alvo).filter(this::elegivelParaReserva)
                .map(this::reservarAtendimento);
    }

    @Transactional
    public void registrarResultado(UUID reservaId, ResultadoPrimeiroDisparoRequest resultado) {
        String identificadorMeta = StringUtils.hasText(resultado.metaMessageId()) ? resultado.metaMessageId().strip() : null;
        String codigoFalha = resultado.codigoFalha();
        if (identificadorMeta != null) {
            eventosWhatsapp.bloquearPorMensagem(identificadorMeta);
        }
        var tentativa = tentativas.buscarPorReservaParaAtualizar(reservaId)
                .orElseThrow(ReservaNaoEncontradaException::new);
        var atendimento = atendimentos.buscarPorIdParaAtualizar(tentativa.getAtendimento().getId())
                .orElseThrow(ReservaNaoEncontradaException::new);
        if (!reservaId.equals(atendimento.getReservaId())) {
            if (identificadorMeta != null && identificadorMeta.equals(tentativa.getMetaMessageId())
                    || identificadorMeta == null && tentativa.getMetaMessageId() == null
                            && Objects.equals(tentativa.getCodigoFalha(), codigoFalha)) {
                return;
            }
            throw new AtendimentoConflitanteException("A reserva já não é a tentativa atual do atendimento.");
        }

        if (atendimento.getStatusPrimeiroEnvio() != StatusPrimeiroEnvio.EM_ENVIO) {
            if (identificadorMeta != null && identificadorMeta.equals(tentativa.getMetaMessageId())) {
                eventosWhatsapp.processarPendentes(atendimento);
                return;
            }
            if (identificadorMeta == null && tentativa.getMetaMessageId() == null
                    && Objects.equals(tentativa.getCodigoFalha(), codigoFalha)) {
                return;
            }
            throw new AtendimentoConflitanteException("A reserva já tem um resultado diferente.");
        }

        if (identificadorMeta == null) {
            Instant agora = Instant.now();
            atendimento.registrarFalhaPrimeiroEnvio(codigoFalha, agora);
            tentativa.registrarFalha(codigoFalha, resultado.descricaoFalhaOriginal(),
                    ClassificadorFalhasWhatsapp.descricaoSimplificada(codigoFalha),
                    ClassificadorFalhasWhatsapp.categoria(codigoFalha), agora);
            return;
        }

        Instant agora = Instant.now();
        atendimento.registrarAceitacao(identificadorMeta, agora);
        tentativa.registrarAceitacao(identificadorMeta, agora);
        try {
            atendimentos.flush();
        } catch (DataIntegrityViolationException excecao) {
            if (excecao.getCause() instanceof ConstraintViolationException violacao
                    && (META_ID_UNICO.equals(violacao.getConstraintName())
                            || META_ID_TENTATIVA_UNICO.equals(violacao.getConstraintName()))) {
                throw new AtendimentoConflitanteException("Esse identificador da Meta já pertence a outro disparo.");
            }
            throw excecao;
        }
        eventosWhatsapp.processarPendentes(atendimento);
    }

    private boolean elegivelParaReserva(Atendimento atendimento) {
        var contato = atendimento.getContato();
        return atendimento.getStatus() == StatusAtendimento.AGUARDANDO_CONTATO
                && atendimento.getStatusPrimeiroEnvio() == StatusPrimeiroEnvio.PENDENTE
                && contato.isAutorizacaoContato()
                && (contato.getOrigemCadastro() == br.com.igrejabatistaimagem.consolidacao.enums.OrigemCadastroContato.FORMULARIO
                        || contato.getOrigemCadastro() == br.com.igrejabatistaimagem.consolidacao.enums.OrigemCadastroContato.IMPORTACAO)
                && contato.getPrimeiroDisparoReservadoEm() == null
                && !tentativas.existsByContatoId(contato.getId())
                && formularios.existsByAtendimentoIdAndStatusTriagemAndRecorrenteFalseAndAutorizacaoContatoTrue(
                        atendimento.getId(), StatusTriagem.VINCULADO)
                && !formularios.existsByAtendimentoIdAndStatusTriagemIn(atendimento.getId(),
                        java.util.List.of(StatusTriagem.PENDENTE, StatusTriagem.DADOS_INSUFICIENTES,
                                StatusTriagem.NUMERO_INCORRETO, StatusTriagem.TELEFONE_EM_USO,
                                StatusTriagem.DECISAO_AUSENTE, StatusTriagem.DECISAO_INVALIDA));
    }

    private ReservaPrimeiroDisparoResponse reservarAtendimento(Atendimento atendimento) {
        UUID reservaId = UUID.randomUUID();
        Instant agora = Instant.now();
        atendimento.reservarPrimeiroEnvio(reservaId, agora);
        var contato = atendimento.getContato();
        contato.registrarReservaPrimeiroDisparo(agora);
        tentativas.save(new TentativaPrimeiroDisparo(atendimento, reservaId, agora));
        return new ReservaPrimeiroDisparoResponse(
                atendimento.getId(), reservaId, contato.getId(), contato.getTelefone(), contato.getNome());
    }

}
