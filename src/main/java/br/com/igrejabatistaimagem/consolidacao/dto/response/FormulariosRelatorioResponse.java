package br.com.igrejabatistaimagem.consolidacao.dto.response;

import java.time.LocalDate;
import java.util.List;

public record FormulariosRelatorioResponse(LocalDate inicio, LocalDate fim, long recebidos, long online,
        long importados, long legados, long vinculados, long pendentes, List<ContagemRelatorio> porStatus,
        List<OrigemRelatorio> porOrigem, List<ContagemRelatorio> porTipo) {
}
