package br.com.igrejabatistaimagem.consolidacao.controller;

import java.time.LocalDate;
import java.util.UUID;

import lombok.RequiredArgsConstructor;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import br.com.igrejabatistaimagem.consolidacao.dto.response.ResumoRelatorioResponse;
import br.com.igrejabatistaimagem.consolidacao.enums.TipoOrigemFormulario;
import br.com.igrejabatistaimagem.consolidacao.service.RelatorioService;

@RestController
@RequestMapping("/api/v1/relatorios")
@RequiredArgsConstructor
public class RelatorioController {

    private final RelatorioService relatorios;

    @GetMapping("/resumo")
    public ResumoRelatorioResponse resumo(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate inicio,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fim,
            @RequestParam(required = false) TipoOrigemFormulario tipo,
            @RequestParam(required = false) UUID origemId) {
        return relatorios.consultar(inicio, fim, tipo, origemId);
    }
}
