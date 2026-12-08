package br.com.igrejabatistaimagem.consolidacao.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record EventoWhatsappRequest(
        @NotBlank(message = "Informe o identificador da mensagem na Meta.")
        @Size(max = 512, message = "O identificador da mensagem na Meta é muito longo.") String metaMessageId,
        @NotBlank(message = "Informe o status do evento.")
        @Pattern(regexp = "sent|delivered|read|failed", message = "Informe um status de envio do WhatsApp.") String status,
        @NotBlank(message = "Informe o horário do evento.")
        @Pattern(regexp = "[0-9]{1,12}", message = "Informe o horário em segundos desde a época Unix.") String timestamp,
        @Size(max = 32, message = "O telefone do destinatário é muito longo.") String telefone,
        @Size(max = 64, message = "O identificador do número comercial é muito longo.") String phoneNumberId,
        @Pattern(regexp = "[0-9]{1,20}", message = "Informe o código numérico da Meta.") String codigoFalha,
        @Size(max = 4000, message = "A descrição da falha é muito longa.") String descricaoFalhaOriginal) {
}
