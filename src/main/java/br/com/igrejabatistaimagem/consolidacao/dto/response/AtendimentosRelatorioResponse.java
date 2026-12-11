package br.com.igrejabatistaimagem.consolidacao.dto.response;

import java.time.LocalDate;
import java.util.List;

public record AtendimentosRelatorioResponse(LocalDate inicio, LocalDate fim, long criadosNoPeriodo,
        List<ContagemRelatorio> porStatusAtual, EventosNoPeriodo eventosNoPeriodo) {

    public record EventosNoPeriodo(long envios, long entregas, long leituras, long respostas,
            long falhas, long iniciosManuais, long conclusoes, long encerramentos) {
    }
}
