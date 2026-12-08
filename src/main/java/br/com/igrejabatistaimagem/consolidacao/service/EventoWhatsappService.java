package br.com.igrejabatistaimagem.consolidacao.service;

import java.time.Instant;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import br.com.igrejabatistaimagem.consolidacao.dto.request.EventoWhatsappRequest;
import br.com.igrejabatistaimagem.consolidacao.entity.Atendimento;
import br.com.igrejabatistaimagem.consolidacao.enums.TipoEventoWhatsapp;
import br.com.igrejabatistaimagem.consolidacao.repository.AtendimentoRepository;
import br.com.igrejabatistaimagem.consolidacao.repository.EventoWhatsappRepository;
import br.com.igrejabatistaimagem.consolidacao.repository.TentativaPrimeiroDisparoRepository;

@Service
@RequiredArgsConstructor
public class EventoWhatsappService {

    private final EventoWhatsappRepository eventos;
    private final ValidadorNumeroWhatsapp numeroWhatsapp;
    private final AtendimentoRepository atendimentos;
    private final TentativaPrimeiroDisparoRepository tentativas;

    @Transactional
    public void receber(EventoWhatsappRequest requisicao) {
        numeroWhatsapp.validar(requisicao.phoneNumberId());
        String metaMessageId = requisicao.metaMessageId().strip();
        Instant ocorridoEm = Instant.ofEpochSecond(Long.parseLong(requisicao.timestamp()));
        TipoEventoWhatsapp tipo = traduzirStatus(requisicao.status());
        bloquearPorMensagem(metaMessageId);

        eventos.inserirSeAusente(metaMessageId, tipo.name(), ocorridoEm,
                limparOpcional(requisicao.telefone()), limparOpcional(requisicao.phoneNumberId()),
                requisicao.codigoFalha(), requisicao.descricaoFalhaOriginal(),
                tipo == TipoEventoWhatsapp.FALHA
                        ? ClassificadorFalhasWhatsapp.descricaoSimplificada(requisicao.codigoFalha()) : null,
                tipo == TipoEventoWhatsapp.FALHA
                        ? ClassificadorFalhasWhatsapp.categoriaPersistida(
                                ClassificadorFalhasWhatsapp.categoria(requisicao.codigoFalha()))
                        : null);
        var atendimento = atendimentos.buscarPorMetaMessageIdParaAtualizar(metaMessageId);
        if (atendimento.isPresent()) {
            processarPendentes(atendimento.get());
        } else {
            tentativas.buscarPorMensagemParaAtualizar(metaMessageId).ifPresent(this::processarTentativaAntiga);
        }
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void bloquearPorMensagem(String metaMessageId) {
        eventos.bloquearPorMensagem(metaMessageId);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public boolean possuiConfirmacaoEntregaOuLeitura(String metaMessageId) {
        return eventos.existsByMetaMessageIdAndTipo(metaMessageId, TipoEventoWhatsapp.ENTREGUE)
                || eventos.existsByMetaMessageIdAndTipo(metaMessageId, TipoEventoWhatsapp.LIDO);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void processarPendentes(Atendimento atendimento) {

        Instant agora = Instant.now();

        var pendentes = eventos.buscarStatusPendentes(
                atendimento.getMetaMessageId(),
                TipoEventoWhatsapp.RESPONDIDO);

        for (var evento : pendentes) {

            atendimento.aplicarEventoPrimeiroEnvio(
                    evento.getTipo(),
                    evento.getOcorridoEm(),
                    evento.getCodigoFalha(),
                    agora);
            tentativas.buscarPorMensagemParaAtualizar(atendimento.getMetaMessageId()).ifPresent(tentativa ->
                    tentativa.aplicarEvento(ClassificadorFalhasWhatsapp.status(evento.getTipo().name()),
                            evento.getCodigoFalha(), evento.getDescricaoFalhaOriginal(),
                            evento.getOcorridoEm()));

            evento.marcarProcessado(agora);
        }
    }

    private void processarTentativaAntiga(br.com.igrejabatistaimagem.consolidacao.entity.TentativaPrimeiroDisparo tentativa) {
        Instant agora = Instant.now();
        var pendentes = eventos.findAllByMetaMessageIdAndProcessadoEmIsNullOrderByOcorridoEmAscIdAsc(
                tentativa.getMetaMessageId());
        for (var evento : pendentes) {
            if (evento.getTipo() != TipoEventoWhatsapp.RESPONDIDO) {
                tentativa.aplicarEvento(ClassificadorFalhasWhatsapp.status(evento.getTipo().name()),
                        evento.getCodigoFalha(), evento.getDescricaoFalhaOriginal(),
                        evento.getOcorridoEm());
            }
            evento.marcarProcessado(agora);
        }
    }

    private static TipoEventoWhatsapp traduzirStatus(String status) {
        return switch (status) {
            case "sent" -> TipoEventoWhatsapp.ENVIADO;
            case "delivered" -> TipoEventoWhatsapp.ENTREGUE;
            case "read" -> TipoEventoWhatsapp.LIDO;
            case "failed" -> TipoEventoWhatsapp.FALHA;
            default -> throw new IllegalArgumentException("Status de evento desconhecido.");
        };
    }

    private static String limparOpcional(String valor) {
        return StringUtils.hasText(valor) ? valor.strip() : null;
    }
}
