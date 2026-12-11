package br.com.igrejabatistaimagem.consolidacao.repository;

import java.util.Optional;
import java.util.UUID;
import java.time.Instant;

import jakarta.persistence.LockModeType;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import br.com.igrejabatistaimagem.consolidacao.entity.Atendimento;
import br.com.igrejabatistaimagem.consolidacao.enums.StatusAtendimento;
import br.com.igrejabatistaimagem.consolidacao.enums.StatusPrimeiroEnvio;
import br.com.igrejabatistaimagem.consolidacao.enums.TipoOrigemFormulario;

public interface AtendimentoRepository extends JpaRepository<Atendimento, UUID>, JpaSpecificationExecutor<Atendimento> {

    @Query("select a.contato.id from Atendimento a where a.id = :id")
    Optional<UUID> buscarContatoId(@Param("id") UUID atendimentoId);

    @Modifying
    @Query(value = """
            INSERT INTO atendimentos (contato_id)
            SELECT :contatoId
            WHERE NOT EXISTS (
                SELECT 1 FROM atendimentos
                WHERE contato_id = :contatoId AND status NOT IN ('CONCLUIDO', 'ENCERRADO')
            )
            ON CONFLICT DO NOTHING
            """, nativeQuery = true)
    int abrirSeAusente(@Param("contatoId") UUID contatoId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select a from Atendimento a
            where a.contato.id = :contatoId and a.status not in
                (br.com.igrejabatistaimagem.consolidacao.enums.StatusAtendimento.CONCLUIDO,
                 br.com.igrejabatistaimagem.consolidacao.enums.StatusAtendimento.ENCERRADO)
            """)
    Optional<Atendimento> buscarPorContatoParaAtualizar(@Param("contatoId") UUID contatoId);

    @Query("""
            select a from Atendimento a where a.contato.id = :contatoId
            and a.status not in
                (br.com.igrejabatistaimagem.consolidacao.enums.StatusAtendimento.CONCLUIDO,
                 br.com.igrejabatistaimagem.consolidacao.enums.StatusAtendimento.ENCERRADO)
            """)
    Optional<Atendimento> buscarAtivoPorContato(@Param("contatoId") UUID contatoId);

    @Query("""
            select a from Atendimento a where a.contato.id = :contatoId
            order by a.criadoEm desc, a.id desc
            """)
    java.util.List<Atendimento> listarHistoricoPorContato(@Param("contatoId") UUID contatoId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Atendimento a where a.metaMessageId = :metaMessageId")
    Optional<Atendimento> buscarPorMetaMessageIdParaAtualizar(@Param("metaMessageId") String metaMessageId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Atendimento a where a.id = :id")
    Optional<Atendimento> buscarPorIdParaAtualizar(@Param("id") UUID id);

    @Query(value = """
            SELECT c.id FROM contatos c JOIN atendimentos a ON a.contato_id = c.id
            WHERE a.status = 'AGUARDANDO_CONTATO' AND a.status_primeiro_envio = 'PENDENTE'
              AND c.autorizacao_contato AND c.origem_cadastro IN ('FORMULARIO', 'IMPORTACAO')
              AND c.primeiro_disparo_reservado_em IS NULL
              AND EXISTS (
                  SELECT 1 FROM formularios f
                  WHERE f.atendimento_id = a.id
                    AND f.status_triagem = 'VINCULADO'
                    AND f.recorrente = FALSE AND f.autorizacao_contato
              )
              AND NOT EXISTS (
                  SELECT 1 FROM formularios f
                  WHERE f.atendimento_id = a.id
                    AND f.status_triagem <> 'VINCULADO'
              )
              AND NOT EXISTS (SELECT 1 FROM tentativas_primeiro_disparo t WHERE t.contato_id = c.id)
            ORDER BY a.criado_em, a.id
            LIMIT 1
            FOR UPDATE OF c SKIP LOCKED
            """, nativeQuery = true)
    Optional<UUID> buscarProximoContatoElegivelParaAtualizar();

}
