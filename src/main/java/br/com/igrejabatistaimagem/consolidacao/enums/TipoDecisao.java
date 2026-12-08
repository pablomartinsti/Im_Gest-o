package br.com.igrejabatistaimagem.consolidacao.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum TipoDecisao {
    CONVERSAO("Conversão"),
    RECONCILIACAO("Reconciliação");

    private final String descricao;
}
