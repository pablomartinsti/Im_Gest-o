package br.com.igrejabatistaimagem.consolidacao.dto.request;

import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import br.com.igrejabatistaimagem.consolidacao.enums.TipoDecisao;

public record FormularioRequest(
        @NotBlank(message = "O nome é obrigatório.") @jakarta.validation.constraints.Size(max=200) String nome,
        @NotBlank(message = "O telefone é obrigatório.") @jakarta.validation.constraints.Size(max=40) String telefone,
        @jakarta.validation.constraints.NotNull(message = "Informe a origem.") UUID origemId,
        @NotNull(message = "Informe o tipo de decisão.") TipoDecisao tipoDecisao) {
}
