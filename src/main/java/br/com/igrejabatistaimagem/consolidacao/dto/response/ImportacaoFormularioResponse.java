package br.com.igrejabatistaimagem.consolidacao.dto.response;

import java.util.Map;
import java.util.List;

import br.com.igrejabatistaimagem.consolidacao.enums.StatusTriagem;

public record ImportacaoFormularioResponse(
        int encontrados,
        int importados,
        int duplicados,
        int pendentes,
        int rejeitados,
        Map<StatusTriagem, Integer> resultados,
        List<ErroLinha> erros) {

    public record ErroLinha(int linha, String codigo, String motivo) {
    }
}
