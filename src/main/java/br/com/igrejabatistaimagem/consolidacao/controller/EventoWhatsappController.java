package br.com.igrejabatistaimagem.consolidacao.controller;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import br.com.igrejabatistaimagem.config.IntegracaoN8nConfig;
import br.com.igrejabatistaimagem.consolidacao.dto.request.EventoWhatsappRequest;
import br.com.igrejabatistaimagem.consolidacao.service.EventoWhatsappService;

@RestController
@RequestMapping(IntegracaoN8nConfig.CAMINHO + "/whatsapp/eventos")
@RequiredArgsConstructor
public class EventoWhatsappController {

    private final EventoWhatsappService eventoWhatsappService;

    @PostMapping
    public ResponseEntity<Void> receber(@Valid @RequestBody EventoWhatsappRequest evento) {
        eventoWhatsappService.receber(evento);
        return ResponseEntity.noContent().build();
    }
}
