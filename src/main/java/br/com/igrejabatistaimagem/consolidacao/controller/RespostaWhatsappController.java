package br.com.igrejabatistaimagem.consolidacao.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import br.com.igrejabatistaimagem.config.IntegracaoN8nConfig;
import br.com.igrejabatistaimagem.consolidacao.dto.request.RespostaWhatsappRequest;
import br.com.igrejabatistaimagem.consolidacao.service.RespostaWhatsappService;

@RestController
@RequestMapping(IntegracaoN8nConfig.CAMINHO + "/whatsapp/respostas")
@RequiredArgsConstructor
public class RespostaWhatsappController {

    private final RespostaWhatsappService respostaWhatsappService;

    @PostMapping
    public ResponseEntity<Void> receber(
            @Valid @RequestBody RespostaWhatsappRequest resposta) {

        respostaWhatsappService.receber(resposta);

        return ResponseEntity.noContent().build();
    }
}