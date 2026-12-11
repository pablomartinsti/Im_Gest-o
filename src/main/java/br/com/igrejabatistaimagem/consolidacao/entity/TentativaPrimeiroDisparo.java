package br.com.igrejabatistaimagem.consolidacao.entity;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import br.com.igrejabatistaimagem.consolidacao.enums.StatusPrimeiroEnvio;
import br.com.igrejabatistaimagem.consolidacao.service.ClassificadorFalhasWhatsapp;

@Entity
@Table(name = "tentativas_primeiro_disparo")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class TentativaPrimeiroDisparo {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "contato_id", nullable = false, updatable = false)
    private Contato contato;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "atendimento_id", nullable = false, updatable = false)
    private Atendimento atendimento;

    @Column(name = "reserva_id", nullable = false, unique = true, updatable = false)
    private UUID reservaId;

    @Column(name = "meta_message_id", unique = true, columnDefinition = "text")
    private String metaMessageId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private StatusPrimeiroEnvio status;

    @Column(name = "codigo_falha", columnDefinition = "text")
    private String codigoFalha;

    @Column(name = "descricao_falha_original", columnDefinition = "text")
    private String descricaoFalhaOriginal;

    @Column(name = "descricao_falha_simplificada", columnDefinition = "text")
    private String descricaoFalhaSimplificada;

    @Column(name = "categoria_falha", length = 24)
    private String categoriaFalha;

    // Metadados históricos; nenhuma nova solicitação de reenvio é criada.
    @Column(name = "solicitada_em", insertable = false, updatable = false)
    private Instant solicitadaEm;

    @Column(name = "solicitada_por", insertable = false, updatable = false)
    private UUID solicitadaPor;

    @Column(name = "iniciado_em", nullable = false, updatable = false)
    private Instant iniciadoEm;

    @Column(name = "concluido_em")
    private Instant concluidoEm;

    @Column(name = "falhou_em")
    private Instant falhouEm;

    @Column(name = "ultimo_evento_em")
    private Instant ultimoEventoEm;

    public TentativaPrimeiroDisparo(Atendimento atendimento, UUID reservaId, Instant agora) {
        this.contato = atendimento.getContato();
        this.atendimento = atendimento;
        this.reservaId = reservaId;
        this.status = StatusPrimeiroEnvio.EM_ENVIO;
        this.iniciadoEm = agora;
    }

    public void registrarAceitacao(String metaMessageId, Instant agora) {
        this.metaMessageId = metaMessageId;
        this.status = StatusPrimeiroEnvio.ACEITO;
        this.concluidoEm = agora;
    }

    public void registrarFalha(String codigo, String descricao, String simplificada, String categoria, Instant agora) {
        this.codigoFalha = codigo;
        this.descricaoFalhaOriginal = descricao;
        this.descricaoFalhaSimplificada = simplificada;
        this.categoriaFalha = ClassificadorFalhasWhatsapp.categoriaPersistida(categoria);
        this.status = StatusPrimeiroEnvio.FALHA;
        this.concluidoEm = agora;
        this.falhouEm = agora;
    }

    public void aplicarEvento(StatusPrimeiroEnvio novoStatus, String codigo, Instant ocorridoEm) {
        if (status == StatusPrimeiroEnvio.LIDO && novoStatus != StatusPrimeiroEnvio.LIDO
                || status == StatusPrimeiroEnvio.ENTREGUE
                        && (novoStatus == StatusPrimeiroEnvio.FALHA || novoStatus == StatusPrimeiroEnvio.ENVIADO
                                || novoStatus == StatusPrimeiroEnvio.ENTREGUE)) {
            return;
        }
        if (ultimoEventoEm != null && ocorridoEm.isBefore(ultimoEventoEm)) {
            return;
        }
        int precedenciaAtual = precedencia(status);
        int precedenciaNova = precedencia(novoStatus);
        if (ultimoEventoEm != null && ocorridoEm.equals(ultimoEventoEm) && precedenciaNova < precedenciaAtual) {
            return;
        }
        this.status = novoStatus;
        this.ultimoEventoEm = ocorridoEm;
        if (codigo != null) {
            this.codigoFalha = codigo;
        }
        if (novoStatus == StatusPrimeiroEnvio.FALHA) {
            this.falhouEm = ocorridoEm;
        }
    }

    public void aplicarEvento(StatusPrimeiroEnvio novoStatus, String codigo, String descricao, Instant ocorridoEm) {
        StatusPrimeiroEnvio anterior = status;
        Instant ultimoEventoAnterior = ultimoEventoEm;
        aplicarEvento(novoStatus, codigo, ocorridoEm);
        if (novoStatus == StatusPrimeiroEnvio.FALHA && status == StatusPrimeiroEnvio.FALHA
                && (ultimoEventoAnterior == null || !ocorridoEm.isBefore(ultimoEventoAnterior))
                && (anterior != StatusPrimeiroEnvio.LIDO && anterior != StatusPrimeiroEnvio.ENTREGUE
                        || ocorridoEm.isAfter(ultimoEventoAnterior))) {
            this.descricaoFalhaOriginal = descricao;
            this.descricaoFalhaSimplificada = ClassificadorFalhasWhatsapp.descricaoSimplificada(this.codigoFalha);
            this.categoriaFalha = ClassificadorFalhasWhatsapp.categoriaPersistida(
                    ClassificadorFalhasWhatsapp.categoria(this.codigoFalha));
            this.falhouEm = ocorridoEm;
        }
    }

    private static int precedencia(StatusPrimeiroEnvio valor) {
        return switch (valor) {
            case PENDENTE, EM_ENVIO -> 0;
            case FALHA -> 1;
            case ACEITO -> 2;
            case ENVIADO -> 3;
            case ENTREGUE -> 4;
            case LIDO -> 5;
        };
    }
}
