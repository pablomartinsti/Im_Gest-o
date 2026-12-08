package br.com.igrejabatistaimagem.consolidacao.dto.request;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import org.springframework.util.StringUtils;

public record ResultadoPrimeiroDisparoRequest(
        @Size(max = 512, message = "O identificador da mensagem na Meta é muito longo.") String metaMessageId,
        @Pattern(regexp = "[0-9]{1,20}", message = "Informe o código numérico da Meta.") String codigoFalha,
        @Size(max = 2000, message = "A descrição da falha é muito longa.") String descricaoFalhaOriginal) {

    @AssertTrue(message = "Informe o identificador da mensagem na Meta ou o código de falha.")
    public boolean isResultadoValido() {
        return StringUtils.hasText(metaMessageId) != (codigoFalha != null);
    }
}
