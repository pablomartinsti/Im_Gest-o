package br.com.igrejabatistaimagem.consolidacao.dto.response;

import java.time.Instant;
import java.util.UUID;
import br.com.igrejabatistaimagem.consolidacao.enums.StatusTriagem;
import br.com.igrejabatistaimagem.consolidacao.enums.TipoDecisao;

public record FormularioAtendimentoResponse(UUID id, Instant dataOriginal, Instant importadoEm,
        TipoDecisao tipoDecisao, StatusTriagem statusTriagem, boolean recorrente, OrigemFormularioResponse origem) {
}
