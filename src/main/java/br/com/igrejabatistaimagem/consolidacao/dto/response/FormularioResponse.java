package br.com.igrejabatistaimagem.consolidacao.dto.response;

import java.time.Instant;
import java.util.UUID;

import tools.jackson.databind.JsonNode;

import br.com.igrejabatistaimagem.consolidacao.enums.StatusTriagem;
import br.com.igrejabatistaimagem.consolidacao.enums.TipoDecisao;

public record FormularioResponse(
        UUID id,
        JsonNode dadosOriginais,
        JsonNode dadosCorrigidos,
        StatusTriagem statusTriagem,
        UUID contatoId,
        Instant importadoEm,
        Instant dataOriginal,
        UUID origemId,
        TipoDecisao tipoDecisao,
        boolean autorizacaoContato,
        boolean recorrente,
        UUID atendimentoId,
        UUID atendimentoAtivoId) {
}
