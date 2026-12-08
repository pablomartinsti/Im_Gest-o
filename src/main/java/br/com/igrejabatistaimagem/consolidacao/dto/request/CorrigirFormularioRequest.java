package br.com.igrejabatistaimagem.consolidacao.dto.request;

import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import br.com.igrejabatistaimagem.consolidacao.enums.TipoDecisao;

public record CorrigirFormularioRequest(
        @NotBlank @Size(max = 200) String nome,
        @NotBlank @Size(max = 40) String telefone,
        @NotNull UUID origemId,
        @NotNull TipoDecisao tipoDecisao,
        Boolean autorizacaoContato) {
}
