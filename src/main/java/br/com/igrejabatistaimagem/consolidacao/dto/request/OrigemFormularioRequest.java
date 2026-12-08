package br.com.igrejabatistaimagem.consolidacao.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import br.com.igrejabatistaimagem.consolidacao.enums.TipoOrigemFormulario;

public record OrigemFormularioRequest(
        @NotBlank(message = "Informe o nome da origem.")
        @Size(max = 200, message = "O nome da origem deve ter até 200 caracteres.") String nome,
        @NotNull(message = "Informe o tipo da origem.") TipoOrigemFormulario tipo) {
}
