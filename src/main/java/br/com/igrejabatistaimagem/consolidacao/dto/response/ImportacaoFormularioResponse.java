package br.com.igrejabatistaimagem.consolidacao.dto.response;

import java.util.Map;

import br.com.igrejabatistaimagem.consolidacao.enums.StatusTriagem;

public record ImportacaoFormularioResponse(
        int recebidos,
        int importados,
        int jaImportados,
        Map<StatusTriagem, Integer> resultados) {
}
