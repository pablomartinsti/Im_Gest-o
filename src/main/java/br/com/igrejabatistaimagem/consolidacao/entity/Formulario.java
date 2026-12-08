package br.com.igrejabatistaimagem.consolidacao.entity;

import java.time.Instant;
import java.util.Objects;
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

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import br.com.igrejabatistaimagem.consolidacao.enums.StatusTriagem;
import br.com.igrejabatistaimagem.consolidacao.enums.TipoDecisao;

@Entity
@Table(name = "formularios")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Formulario {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "dados_originais", columnDefinition = "jsonb", nullable = false, updatable = false)
    private String dadosOriginais;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "dados_corrigidos", columnDefinition = "jsonb")
    private String dadosCorrigidos;

    @Enumerated(EnumType.STRING)
    @Column(name = "status_triagem", nullable = false, length = 24)
    private StatusTriagem statusTriagem;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "contato_id")
    private Contato contato;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "atendimento_id")
    private Atendimento atendimento;

    @Enumerated(EnumType.STRING)
    @Column(name = "tipo_decisao", length = 16)
    private TipoDecisao tipoDecisao;

    @Column(name = "origem_registro", nullable = false, length = 16)
    private String origemRegistro = "LEGADO";

    @Column(nullable = false)
    private boolean recorrente;

    @Column(name = "autorizacao_contato", nullable = false)
    private boolean autorizacaoContato;

    @Column(name = "importado_em", nullable = false, updatable = false)
    private Instant importadoEm;

    @Column(name = "chave_importacao", columnDefinition = "text", updatable = false)
    private String chaveImportacao;

    @Column(name = "origem_id")
    private UUID origemId;

    public Formulario(String dadosOriginais, UUID origemId) {
        this(dadosOriginais, origemId, null);
    }

    public Formulario(String dadosOriginais, UUID origemId, TipoDecisao tipoDecisao) {
        this(dadosOriginais, origemId, tipoDecisao, "FORMULARIO");
    }

    public Formulario(String dadosOriginais, UUID origemId, TipoDecisao tipoDecisao, String origemRegistro) {
        this(dadosOriginais, origemId, tipoDecisao, origemRegistro, false);
    }

    public Formulario(String dadosOriginais, UUID origemId, TipoDecisao tipoDecisao, String origemRegistro,
            boolean autorizacaoContato) {
        this.dadosOriginais = dadosOriginais;
        this.origemId = Objects.requireNonNull(origemId);
        this.tipoDecisao = tipoDecisao;
        this.origemRegistro = Objects.requireNonNull(origemRegistro);
        this.autorizacaoContato = autorizacaoContato;
        this.statusTriagem = StatusTriagem.PENDENTE;
        this.importadoEm = Instant.now();
    }

    public void atribuirOrigemLegada(UUID origemId) {
        if (this.origemId != null) throw new IllegalStateException("Origem já atribuída.");
        this.origemId = Objects.requireNonNull(origemId);
    }

    public void vincular(Contato contato, Atendimento atendimento, boolean recorrente) {
        this.contato = Objects.requireNonNull(contato);
        this.atendimento = Objects.requireNonNull(atendimento);
        this.recorrente = recorrente;
        this.statusTriagem = StatusTriagem.VINCULADO;
    }

    public void marcarRecorrente() {
        this.recorrente = true;
    }

    public void corrigir(String dadosCorrigidos, UUID origemId, TipoDecisao tipoDecisao,
            boolean autorizacaoContato) {
        this.dadosCorrigidos = Objects.requireNonNull(dadosCorrigidos);
        this.origemId = Objects.requireNonNull(origemId);
        this.tipoDecisao = Objects.requireNonNull(tipoDecisao);
        this.autorizacaoContato = autorizacaoContato;
    }

    public void alterarStatusTriagem(StatusTriagem status) {
        this.statusTriagem = Objects.requireNonNull(status);
    }

    public void registrarTriagem(StatusTriagem status) {
        if (Objects.requireNonNull(status) == StatusTriagem.VINCULADO) {
            throw new IllegalArgumentException("Vincule um contato para concluir a triagem como vinculada.");
        }
        this.statusTriagem = status;
        this.contato = null;
        this.atendimento = null;
    }
}
