package br.com.igrejabatistaimagem.consolidacao.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record RespostaWhatsappRequest(

        @NotBlank(message = "Informe o identificador da mensagem na Meta.")
        @Size(max = 512)
        String metaMessageId,

        @NotBlank(message = "Informe o telefone do remetente.")
        @Pattern(regexp = "\\+?[0-9]{8,15}")
        String telefone,

        @NotBlank(message = "Informe o horário da resposta.")
        @Pattern(regexp = "[0-9]{1,12}")
        String timestamp,

        @Size(max = 64)
        String phoneNumberId

) {
}