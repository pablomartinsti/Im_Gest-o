package br.com.igrejabatistaimagem.consolidacao.repository;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.Lock;
import jakarta.persistence.LockModeType;

import br.com.igrejabatistaimagem.consolidacao.entity.Contato;

public interface ContatoRepository extends JpaRepository<Contato, UUID> {

    Optional<Contato> findByTelefone(String telefone);

    @Modifying
    @Query(value = """
            INSERT INTO contatos (nome, telefone, idade, bairro, autorizacao_contato, origem_cadastro)
            VALUES (:nome, :telefone, :idade, :bairro, :autorizacaoContato, :origemCadastro)
            ON CONFLICT ON CONSTRAINT uq_contatos_telefone DO NOTHING
            """, nativeQuery = true)
    int inserirSeTelefoneDisponivel(
            @Param("nome") String nome,
            @Param("telefone") String telefone,
            @Param("idade") Short idade,
            @Param("bairro") String bairro,
            @Param("autorizacaoContato") boolean autorizacaoContato,
            @Param("origemCadastro") String origemCadastro);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Contato c where c.id = :id")
    Optional<Contato> buscarPorIdParaAtualizar(@Param("id") UUID id);
}
