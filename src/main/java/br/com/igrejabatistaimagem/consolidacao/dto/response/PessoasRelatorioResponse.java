package br.com.igrejabatistaimagem.consolidacao.dto.response;

import java.time.LocalDate;
import java.util.List;

public record PessoasRelatorioResponse(LocalDate inicio, LocalDate fim, long pessoasUnicas, long pessoasNovas,
        long pessoasRecorrentes, long conversoes, long reconciliacoes,
        List<OrigemRelatorio> porOrigem, List<ContagemRelatorio> porTipo) {
}
