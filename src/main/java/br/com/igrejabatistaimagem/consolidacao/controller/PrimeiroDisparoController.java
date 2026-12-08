package br.com.igrejabatistaimagem.consolidacao.controller;

import java.util.UUID;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import br.com.igrejabatistaimagem.config.IntegracaoN8nConfig;
import br.com.igrejabatistaimagem.consolidacao.dto.request.ReservaPrimeiroDisparoRequest;
import br.com.igrejabatistaimagem.consolidacao.dto.request.ResultadoPrimeiroDisparoRequest;
import br.com.igrejabatistaimagem.consolidacao.dto.response.ReservaPrimeiroDisparoResponse;
import br.com.igrejabatistaimagem.consolidacao.service.PrimeiroDisparoService;

@RestController
@RequestMapping(IntegracaoN8nConfig.CAMINHO + "/primeiro-disparo/reservas")
@RequiredArgsConstructor
public class PrimeiroDisparoController {

    private final PrimeiroDisparoService primeiroDisparoService;

    @PostMapping
    public ResponseEntity<ReservaPrimeiroDisparoResponse> reservar(@RequestBody ReservaPrimeiroDisparoRequest requisicao) {
        return primeiroDisparoService.reservar(requisicao.contatoId())
                .map(reserva -> ResponseEntity.status(HttpStatus.CREATED).body(reserva))
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @PutMapping("/{reservaId}/resultado")
    public ResponseEntity<Void> registrarResultado(@PathVariable UUID reservaId,
            @Valid @RequestBody ResultadoPrimeiroDisparoRequest resultado) {
        primeiroDisparoService.registrarResultado(reservaId, resultado);
        return ResponseEntity.noContent().build();
    }
}
