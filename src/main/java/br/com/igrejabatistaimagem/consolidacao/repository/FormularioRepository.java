package br.com.igrejabatistaimagem.consolidacao.repository;

import java.util.UUID;
import java.time.Instant;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import br.com.igrejabatistaimagem.consolidacao.entity.Formulario;
import br.com.igrejabatistaimagem.consolidacao.enums.StatusTriagem;

public interface FormularioRepository extends JpaRepository<Formulario, UUID> {

    Page<Formulario> findAllByStatusTriagem(StatusTriagem status, Pageable pagina);

    @Modifying
    @Query(value = """
            INSERT INTO formularios
                (id, dados_originais, chave_importacao, origem_id, tipo_decisao, autorizacao_contato, origem_registro, data_original)
            VALUES (:id, CAST(:dados AS jsonb), :chave, :origemId, :tipoDecisao, :autorizacaoContato, 'IMPORTACAO', :dataOriginal)
            ON CONFLICT (chave_importacao) DO NOTHING
            """, nativeQuery = true)
    int inserirSeAusente(@Param("id") UUID id, @Param("dados") String dados, @Param("chave") String chave,
            @Param("origemId") UUID origemId, @Param("tipoDecisao") String tipoDecisao,
            @Param("autorizacaoContato") boolean autorizacaoContato, @Param("dataOriginal") Instant dataOriginal);

    @Modifying
    @Query(value = """
            INSERT INTO historico_correcao_formulario
                (formulario_id, dados_anteriores, dados_novos, responsavel_id)
            VALUES (:formularioId, CAST(:anteriores AS jsonb), CAST(:novos AS jsonb), :responsavelId)
            """, nativeQuery = true)
    int registrarCorrecao(@Param("formularioId") UUID formularioId,
            @Param("anteriores") String anteriores, @Param("novos") String novos,
            @Param("responsavelId") UUID responsavelId);

    boolean existsByAtendimentoIdAndStatusTriagemAndRecorrenteFalseAndAutorizacaoContatoTrue(
            UUID atendimentoId, StatusTriagem status);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select f from Formulario f where f.id = :id")
    java.util.Optional<Formulario> buscarParaAtualizar(@Param("id") UUID id);

    boolean existsByAtendimentoIdAndStatusTriagemIn(
            UUID atendimentoId, java.util.Collection<StatusTriagem> statuses);
}
