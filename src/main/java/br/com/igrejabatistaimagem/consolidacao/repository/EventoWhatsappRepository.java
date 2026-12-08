package br.com.igrejabatistaimagem.consolidacao.repository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import br.com.igrejabatistaimagem.consolidacao.entity.EventoWhatsapp;
import br.com.igrejabatistaimagem.consolidacao.enums.TipoEventoWhatsapp;

public interface EventoWhatsappRepository extends JpaRepository<EventoWhatsapp, UUID> {

        @Modifying
        @Query(value = """
                        INSERT INTO eventos_whatsapp (
                            meta_message_id, tipo, ocorrido_em, telefone, phone_number_id, codigo_falha,
                            descricao_falha_original, descricao_falha_simplificada, categoria_falha, falhou_em)
                        VALUES (
                            :metaMessageId, :tipo, :ocorridoEm, :telefone, :phoneNumberId, :codigoFalha,
                            :descricaoOriginal, :descricaoSimplificada, :categoriaFalha,
                            CASE WHEN :tipo = 'FALHA'
                                THEN CAST(:ocorridoEm AS timestamptz)
                                ELSE CAST(NULL AS timestamptz)
                            END)
                        ON CONFLICT ON CONSTRAINT uq_eventos_whatsapp_identidade DO NOTHING
                        """, nativeQuery = true)
        int inserirSeAusente(@Param("metaMessageId") String metaMessageId, @Param("tipo") String tipo,
                        @Param("ocorridoEm") Instant ocorridoEm, @Param("telefone") String telefone,
                        @Param("phoneNumberId") String phoneNumberId, @Param("codigoFalha") String codigoFalha,
                        @Param("descricaoOriginal") String descricaoOriginal,
                        @Param("descricaoSimplificada") String descricaoSimplificada,
                        @Param("categoriaFalha") String categoriaFalha);

        List<EventoWhatsapp> findAllByMetaMessageIdAndProcessadoEmIsNullOrderByOcorridoEmAscIdAsc(String metaMessageId);

        List<EventoWhatsapp> findAllByMetaMessageIdOrderByOcorridoEmAsc(String metaMessageId);

        boolean existsByMetaMessageIdAndTipo(String metaMessageId, TipoEventoWhatsapp tipo);

        @Query("""
                        SELECT e FROM EventoWhatsapp e
                        WHERE e.metaMessageId = :metaMessageId
                        AND e.processadoEm IS NULL
                        AND e.tipo <> :tipoExcluido
                        ORDER BY e.ocorridoEm ASC, e.id ASC
                        """)
        List<EventoWhatsapp> buscarStatusPendentes(
                        @Param("metaMessageId") String metaMessageId,
                        @Param("tipoExcluido") TipoEventoWhatsapp tipoExcluido);

        @Query(value = """
                        SELECT 1 FROM pg_advisory_xact_lock(hashtextextended(CAST(:metaMessageId AS text), 0))
                        """, nativeQuery = true)
        int bloquearPorMensagem(@Param("metaMessageId") String metaMessageId);
}
