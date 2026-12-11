package br.com.igrejabatistaimagem.consolidacao.dto.response;

import java.util.UUID;
import br.com.igrejabatistaimagem.consolidacao.enums.TipoOrigemFormulario;

public record OrigemRelatorio(UUID id, String nome, TipoOrigemFormulario tipo, long total) {
}
