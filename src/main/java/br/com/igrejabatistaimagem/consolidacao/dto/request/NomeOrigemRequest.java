package br.com.igrejabatistaimagem.consolidacao.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record NomeOrigemRequest(@NotBlank @Size(max = 200) String nome) {
}
