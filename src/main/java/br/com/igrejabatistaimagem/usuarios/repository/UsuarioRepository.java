package br.com.igrejabatistaimagem.usuarios.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import br.com.igrejabatistaimagem.usuarios.entity.Usuario;
import br.com.igrejabatistaimagem.usuarios.enums.PerfilUsuario;

public interface UsuarioRepository extends JpaRepository<Usuario, UUID> {
    Optional<Usuario> findByEmail(String email);

    boolean existsByPerfil(PerfilUsuario perfil);

    @Modifying
    @Query(value = """
            INSERT INTO usuarios (id, nome, email, senha_hash, perfil)
            VALUES (gen_random_uuid(), 'Administrador inicial', :email, :senhaHash, 'ADMIN')
            ON CONFLICT DO NOTHING
            """, nativeQuery = true)
    int inserirAdministradorInicial(@Param("email") String email, @Param("senhaHash") String senhaHash);

    // Bloqueia as contas na mesma ordem, inclusive em alterações cruzadas entre secretarias.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from Usuario u where u.id = :solicitante or u.id = :gerenciado order by u.id")
    List<Usuario> buscarParaGestao(@Param("solicitante") UUID solicitante, @Param("gerenciado") UUID gerenciado);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from Usuario u where u.id = :id")
    Optional<Usuario> buscarParaAtualizar(@Param("id") UUID id);
}
