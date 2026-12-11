package br.com.igrejabatistaimagem.consolidacao.repository;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.Lock;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import br.com.igrejabatistaimagem.consolidacao.entity.Contato;

public interface ContatoRepository extends JpaRepository<Contato, UUID>, JpaSpecificationExecutor<Contato> {

    Optional<Contato> findByTelefone(String telefone);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Contato c where c.telefone = :telefone")
    Optional<Contato> buscarPorTelefoneParaAtualizar(@Param("telefone") String telefone);

    @Modifying
    @Query(value = """
            INSERT INTO contatos (nome, telefone, autorizacao_contato, origem_cadastro)
            VALUES (:nome, :telefone, :autorizacaoContato, :origemCadastro)
            ON CONFLICT ON CONSTRAINT uq_contatos_telefone DO NOTHING
            """, nativeQuery = true)
    int inserirSeTelefoneDisponivel(
            @Param("nome") String nome,
            @Param("telefone") String telefone,
            @Param("autorizacaoContato") boolean autorizacaoContato,
            @Param("origemCadastro") String origemCadastro);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Contato c where c.id = :id")
    Optional<Contato> buscarPorIdParaAtualizar(@Param("id") UUID id);
}
