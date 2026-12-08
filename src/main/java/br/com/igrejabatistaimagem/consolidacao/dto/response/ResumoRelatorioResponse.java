package br.com.igrejabatistaimagem.consolidacao.dto.response;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record ResumoRelatorioResponse(
        LocalDate inicio,
        LocalDate fim,
        long formularios,
        long contatosUnicos,
        List<Contagem> decisoes,
        List<OrigemContagem> origens,
        List<Contagem> atendimentosPorStatus,
        List<Contagem> primeiroEnvioPorStatus,
        long atendimentosComResposta,
        long atendimentosComEnvio,
        long atendimentosComEntrega,
        long atendimentosComLeitura,
        long contatosNovos,
        long contatosRecorrentes,
        long pendenciasTriagem,
        long atendimentosIniciadosManualmente,
        long falhasPrimeiroDisparo,
        long novasTentativasPrimeiroDisparo) {

    public record Contagem(String chave, long total) {
    }

    public record OrigemContagem(UUID id, String nome, String tipo, long total) {
    }
}
