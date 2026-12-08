package br.com.igrejabatistaimagem.consolidacao.entity;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.SourceType;
import org.hibernate.annotations.UpdateTimestamp;

import br.com.igrejabatistaimagem.consolidacao.enums.OrigemCadastroContato;

@Entity
@Table(name = "contatos")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Contato {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Setter
    @Column(nullable = false, columnDefinition = "text")
    private String nome;

    @Setter
    @Column(nullable = false, length = 16)
    private String telefone;

    @Setter
    private Short idade;

    @Setter
    @Column(columnDefinition = "text")
    private String bairro;

    @Column(name = "autorizacao_contato", nullable = false)
    private boolean autorizacaoContato;

    @Enumerated(EnumType.STRING)
    @Column(name = "origem_cadastro", nullable = false, length = 16)
    private OrigemCadastroContato origemCadastro = OrigemCadastroContato.MANUAL;

    @Column(name = "primeiro_disparo_reservado_em")
    private Instant primeiroDisparoReservadoEm;

    @CreationTimestamp(source = SourceType.DB)
    @Column(name = "criado_em", nullable = false, updatable = false)
    private Instant criadoEm;

    @UpdateTimestamp(source = SourceType.DB)
    @Column(name = "atualizado_em", nullable = false)
    private Instant atualizadoEm;

    public Contato(String nome, String telefone, Short idade, String bairro) {
        this(nome, telefone, idade, bairro, false, OrigemCadastroContato.MANUAL);
    }

    public Contato(String nome, String telefone, Short idade, String bairro,
            boolean autorizacaoContato, OrigemCadastroContato origemCadastro) {
        this.nome = nome;
        this.telefone = telefone;
        this.idade = idade;
        this.bairro = bairro;
        this.autorizacaoContato = autorizacaoContato;
        this.origemCadastro = origemCadastro;
    }

    public void registrarReservaPrimeiroDisparo(Instant agora) {
        bloquearPrimeiroDisparo(agora);
    }

    public void bloquearPrimeiroDisparo(Instant agora) {
        if (this.primeiroDisparoReservadoEm == null) {
            this.primeiroDisparoReservadoEm = agora;
        }
    }

    public void alterarAutorizacaoContato(boolean autorizacaoContato) {
        this.autorizacaoContato = autorizacaoContato;
    }
}
