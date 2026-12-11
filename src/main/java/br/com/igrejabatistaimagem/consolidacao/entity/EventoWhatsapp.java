package br.com.igrejabatistaimagem.consolidacao.entity;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import br.com.igrejabatistaimagem.consolidacao.enums.TipoEventoWhatsapp;

@Entity
@Table(name = "eventos_whatsapp")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class EventoWhatsapp {

    @Id
    private UUID id;

    @Column(name = "meta_message_id", nullable = false, updatable = false, columnDefinition = "text")
    private String metaMessageId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 16)
    private TipoEventoWhatsapp tipo;

    @Column(name = "ocorrido_em", nullable = false, updatable = false)
    private Instant ocorridoEm;

    @Column(name = "recebido_em", nullable = false, updatable = false)
    private Instant recebidoEm;

    @Column(name = "processado_em")
    private Instant processadoEm;

    @Column(updatable = false, length = 32)
    private String telefone;

    @Column(name = "phone_number_id", updatable = false, length = 64)
    private String phoneNumberId;

    @Column(name = "codigo_falha", updatable = false, length = 20)
    private String codigoFalha;

    @Column(name = "descricao_falha_original", updatable = false, columnDefinition = "text")
    private String descricaoFalhaOriginal;

    @Column(name = "descricao_falha_simplificada", updatable = false, columnDefinition = "text")
    private String descricaoFalhaSimplificada;

    @Column(name = "categoria_falha", updatable = false, length = 24)
    private String categoriaFalha;

    @Column(name = "falhou_em", updatable = false)
    private Instant falhouEm;

    @Column(name = "atendimento_id")
    private UUID atendimentoId;

    public void vincularAtendimento(UUID atendimentoId) {
        if (this.atendimentoId != null && !this.atendimentoId.equals(atendimentoId)) {
            throw new IllegalStateException("Evento já vinculado a outro atendimento.");
        }
        this.atendimentoId = java.util.Objects.requireNonNull(atendimentoId);
    }

    public void marcarProcessado(Instant agora) {
        this.processadoEm = agora;
    }
}
