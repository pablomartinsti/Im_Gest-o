package br.com.igrejabatistaimagem.consolidacao.entity;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import br.com.igrejabatistaimagem.consolidacao.enums.StatusAtendimento;
import br.com.igrejabatistaimagem.consolidacao.enums.StatusPrimeiroEnvio;
import br.com.igrejabatistaimagem.consolidacao.enums.TipoEventoWhatsapp;

@Entity
@Table(name = "atendimentos")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Atendimento {

    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "contato_id", nullable = false, updatable = false)
    private Contato contato;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 24)
    private StatusAtendimento status;

    @Enumerated(EnumType.STRING)
    @Column(name = "status_primeiro_envio", nullable = false, length = 16)
    private StatusPrimeiroEnvio statusPrimeiroEnvio;

    @Column(name = "reserva_id", unique = true)
    private UUID reservaId;

    @Column(name = "meta_message_id", columnDefinition = "text", unique = true)
    private String metaMessageId;

    @Column(name = "codigo_falha", columnDefinition = "text")
    private String codigoFalha;

    @Column(name = "criado_em", nullable = false, updatable = false)
    private Instant criadoEm;

    @Column(name = "atualizado_em", nullable = false)
    private Instant atualizadoEm;

    @Column(name = "aceito_em")
    private Instant aceitoEm;

    @Column(name = "primeiro_envio_em")
    private Instant primeiroEnvioEm;

    @Column(name = "primeira_entrega_em")
    private Instant primeiraEntregaEm;

    @Column(name = "primeira_leitura_em")
    private Instant primeiraLeituraEm;

    @Column(name = "primeira_resposta_em")
    private Instant primeiraRespostaEm;

    @Column(name = "encerrado_em")
    private Instant encerradoEm;

    public void reservarPrimeiroEnvio(UUID reservaId, Instant agora) {
        this.reservaId = reservaId;
        this.statusPrimeiroEnvio = StatusPrimeiroEnvio.EM_ENVIO;
        this.atualizadoEm = agora;
    }

    public void registrarAceitacao(String metaMessageId, Instant agora) {
        this.metaMessageId = metaMessageId;
        this.statusPrimeiroEnvio = StatusPrimeiroEnvio.ACEITO;
        this.aceitoEm = agora;
        this.atualizadoEm = agora;
        if (this.status == StatusAtendimento.AGUARDANDO_CONTATO) {
            this.status = StatusAtendimento.AGUARDANDO_ENTREGA;
        }
    }

    public void aplicarEventoPrimeiroEnvio(
            TipoEventoWhatsapp tipo, Instant ocorridoEm, String codigoFalha, Instant agora) {
        switch (tipo) {
            case ENVIADO -> {
                this.primeiroEnvioEm = primeiraOcorrencia(
                        this.primeiroEnvioEm, ocorridoEm);

                if (this.statusPrimeiroEnvio == StatusPrimeiroEnvio.ACEITO) {
                    this.statusPrimeiroEnvio = StatusPrimeiroEnvio.ENVIADO;
                }
            }

            case ENTREGUE -> {
                this.primeiraEntregaEm = primeiraOcorrencia(
                        this.primeiraEntregaEm, ocorridoEm);

                if (this.statusPrimeiroEnvio != StatusPrimeiroEnvio.LIDO) {
                    this.statusPrimeiroEnvio = StatusPrimeiroEnvio.ENTREGUE;
                }

                confirmarEntrega();
            }

            case LIDO -> {
                this.primeiraLeituraEm = primeiraOcorrencia(
                        this.primeiraLeituraEm, ocorridoEm);

                this.statusPrimeiroEnvio = StatusPrimeiroEnvio.LIDO;
                confirmarEntrega();
            }

            case RESPONDIDO -> throw new IllegalArgumentException(
                    "Resposta não é evento do primeiro envio.");

            case FALHA -> {
                if (this.statusPrimeiroEnvio == StatusPrimeiroEnvio.ENTREGUE
                        || this.statusPrimeiroEnvio == StatusPrimeiroEnvio.LIDO) {
                    return;
                }

                this.statusPrimeiroEnvio = StatusPrimeiroEnvio.FALHA;

                if (codigoFalha != null) {
                    this.codigoFalha = codigoFalha;
                }
            }
        }
        this.atualizadoEm = agora;
    }

    public void registrarFalhaPrimeiroEnvio(String codigoFalha, Instant agora) {
        this.codigoFalha = codigoFalha;
        this.statusPrimeiroEnvio = StatusPrimeiroEnvio.FALHA;
        this.atualizadoEm = agora;
    }

    public boolean registrarResposta(Instant ocorridoEm, Instant agora) {
        if (ocorridoEm.isBefore(this.criadoEm.truncatedTo(ChronoUnit.SECONDS))
                || this.encerradoEm != null
                || this.status == StatusAtendimento.CONCLUIDO
                || this.status == StatusAtendimento.ENCERRADO) {
            return false;
        }

        if (this.status == StatusAtendimento.AGUARDANDO_CONTATO
                && this.statusPrimeiroEnvio != StatusPrimeiroEnvio.EM_ENVIO) {
            return false;
        }

        Instant primeira = primeiraOcorrencia(
                this.primeiraRespostaEm, ocorridoEm);

        if (this.status != StatusAtendimento.EM_ATENDIMENTO
                || !primeira.equals(this.primeiraRespostaEm)) {

            this.primeiraRespostaEm = primeira;
            this.status = StatusAtendimento.EM_ATENDIMENTO;
            this.atualizadoEm = agora;
        }
        return true;
    }

    @Column(name = "motivo_finalizacao", length = 500)
    private String motivoFinalizacao;

    @Column(name = "iniciado_manualmente", nullable = false)
    private boolean iniciadoManualmente;

    @Column(name = "iniciado_manualmente_em")
    private Instant iniciadoManualmenteEm;

    @Column(name = "iniciado_manualmente_por")
    private UUID iniciadoManualmentePor;

    @Column(name = "iniciado_manualmente_motivo", length = 500)
    private String iniciadoManualmenteMotivo;

    @Column(name = "finalizado_por")
    private UUID finalizadoPor;

    public void iniciarManualmente(UUID responsavelId, String motivo, Instant agora) {
        if (this.status == StatusAtendimento.CONCLUIDO || this.status == StatusAtendimento.ENCERRADO) {
            throw new IllegalStateException("Atendimento já finalizado.");
        }
        if (this.statusPrimeiroEnvio == StatusPrimeiroEnvio.EM_ENVIO) {
            throw new IllegalStateException("Há um primeiro disparo em processamento.");
        }
        if (!this.contato.isAutorizacaoContato()) {
            throw new IllegalStateException("Não há autorização registrada para contato.");
        }
        this.status = StatusAtendimento.EM_ATENDIMENTO;
        this.iniciadoManualmente = true;
        this.iniciadoManualmenteEm = agora;
        this.iniciadoManualmentePor = responsavelId;
        this.iniciadoManualmenteMotivo = motivo;
        this.contato.bloquearPrimeiroDisparo(agora);
        this.atualizadoEm = agora;
    }

    public void finalizar(StatusAtendimento status, String motivo, UUID responsavelId, Instant agora) {
        if (this.status == StatusAtendimento.CONCLUIDO || this.status == StatusAtendimento.ENCERRADO) {
            throw new IllegalStateException("Atendimento já finalizado.");
        }
        if (status != StatusAtendimento.CONCLUIDO && status != StatusAtendimento.ENCERRADO) {
            throw new IllegalStateException("Informe CONCLUIDO ou ENCERRADO.");
        }
        if (status == StatusAtendimento.CONCLUIDO && this.status != StatusAtendimento.EM_ATENDIMENTO) {
            throw new IllegalStateException("Somente um atendimento em andamento pode ser concluído.");
        }
        if (status == StatusAtendimento.ENCERRADO && (motivo == null || motivo.isBlank())) {
            throw new IllegalStateException("Informe o motivo do encerramento.");
        }
        this.status = status;
        this.atualizadoEm = agora;
        this.encerradoEm = agora;
        this.motivoFinalizacao = motivo;
        this.finalizadoPor = java.util.Objects.requireNonNull(responsavelId);
        this.contato.bloquearPrimeiroDisparo(agora);
    }

    private void confirmarEntrega() {
        this.codigoFalha = null;
        if (this.status == StatusAtendimento.AGUARDANDO_ENTREGA) {
            this.status = StatusAtendimento.AGUARDANDO_RESPOSTA;
        }
    }

    private static Instant primeiraOcorrencia(Instant registrada, Instant ocorrida) {
        return registrada == null || ocorrida.isBefore(registrada) ? ocorrida : registrada;
    }
}
