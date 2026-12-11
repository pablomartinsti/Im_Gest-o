package br.com.igrejabatistaimagem.consolidacao.entity;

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

import br.com.igrejabatistaimagem.consolidacao.enums.TipoOrigemFormulario;

@Entity
@Table(name = "origens_formulario")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class OrigemFormulario {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, columnDefinition = "text")
    private String nome;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 24)
    private TipoOrigemFormulario tipo;

    @Column(nullable = false)
    private int ordem;

    @Column(nullable = false)
    private boolean ativa = true;

    public void alterarAtiva(boolean ativa) { this.ativa = ativa; }

    public void alterarNome(String nome) { this.nome = nome; }

    public OrigemFormulario(String nome, TipoOrigemFormulario tipo, int ordem) {
        this.nome = nome;
        this.tipo = tipo;
        this.ordem = ordem;
    }
}
