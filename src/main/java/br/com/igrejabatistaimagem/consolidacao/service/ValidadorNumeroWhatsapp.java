package br.com.igrejabatistaimagem.consolidacao.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@Component
public class ValidadorNumeroWhatsapp {
    private final String esperado;
    public ValidadorNumeroWhatsapp(@Value("${integracoes.whatsapp.phone-number-id:}") String esperado) {
        this.esperado = esperado.strip();
    }
    public void validar(String recebido) {
        if (!esperado.isEmpty() && !esperado.equals(recebido == null ? "" : recebido.strip()))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Número comercial não autorizado.");
    }
}
