package br.com.igrejabatistaimagem.consolidacao.repository;

import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.LockModeType;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import br.com.igrejabatistaimagem.consolidacao.entity.Atendimento;
import br.com.igrejabatistaimagem.consolidacao.enums.StatusAtendimento;

public interface AtendimentoRepository extends JpaRepository<Atendimento, UUID> {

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
    @Query("select a from Atendimento a where a.reservaId = :reservaId")
    Optional<Atendimento> buscarPorReservaParaAtualizar(@Param("reservaId") UUID reservaId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Atendimento a where a.metaMessageId = :metaMessageId")
    Optional<Atendimento> buscarPorMetaMessageIdParaAtualizar(@Param("metaMessageId") String metaMessageId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Atendimento a where a.id = :id")
    Optional<Atendimento> buscarPorIdParaAtualizar(@Param("id") UUID id);

    @Query(value = """
            SELECT * FROM atendimentos
            WHERE status = 'AGUARDANDO_CONTATO' AND status_primeiro_envio = 'PENDENTE'
              AND EXISTS (
                  SELECT 1 FROM contatos c
                  WHERE c.id = atendimentos.contato_id
                    AND c.autorizacao_contato
                    AND c.origem_cadastro IN ('FORMULARIO', 'IMPORTACAO')
                    AND (c.primeiro_disparo_reservado_em IS NULL OR atendimentos.nova_tentativa_solicitada)
              )
              AND EXISTS (
                  SELECT 1 FROM formularios f
                  WHERE f.atendimento_id = atendimentos.id
                    AND f.status_triagem = 'VINCULADO'
                    AND (f.recorrente = FALSE OR atendimentos.nova_tentativa_solicitada)
              )
              AND NOT EXISTS (
                  SELECT 1 FROM formularios f
                  WHERE f.atendimento_id = atendimentos.id
                    AND f.status_triagem <> 'VINCULADO'
              )
            ORDER BY criado_em, id
            LIMIT 1
            FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    Optional<Atendimento> buscarProximoPendenteParaAtualizar();

    @Override
    @EntityGraph(attributePaths = "contato")
    Page<Atendimento> findAll(Pageable pagina);

    @EntityGraph(attributePaths = "contato")
    Page<Atendimento> findAllByStatus(StatusAtendimento status, Pageable pagina);
}
