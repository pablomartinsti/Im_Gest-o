package br.com.igrejabatistaimagem.usuarios.entity;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import lombok.*;
import br.com.igrejabatistaimagem.usuarios.enums.PerfilUsuario;

@Entity
@Table(name = "usuarios")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Usuario {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    @Column(nullable = false, length = 150)
    private String nome;
    @Column(nullable = false, length = 254, unique = true)
    private String email;
    @Column(name = "senha_hash", nullable = false, length = 100)
    private String senhaHash;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 16)
    private PerfilUsuario perfil;
    @Column(nullable = false)
    private boolean ativo = true;
    @Column(name = "criado_em", nullable = false, updatable = false)
    private Instant criadoEm = Instant.now();
    @Column(name = "versao_token", nullable = false)
    private long versaoToken;

    public Usuario(String nome, String email, String senhaHash, PerfilUsuario perfil) {
        this.nome = nome; this.email = email; this.senhaHash = senhaHash; this.perfil = perfil;
    }
    public void alterarAtivo(boolean ativo) {
        if (this.ativo != ativo) { this.ativo = ativo; versaoToken++; }
    }
    public void trocarSenha(String hash) { this.senhaHash = hash; versaoToken++; }
}
