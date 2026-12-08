package br.com.igrejabatistaimagem.consolidacao.dto.response;

import java.util.UUID;

public record ReservaPrimeiroDisparoResponse(
        UUID atendimentoId, UUID reservaId, UUID contatoId, String telefone, String nome) {
}
