package br.com.igrejabatistaimagem.consolidacao.controller;

import java.util.UUID;
import java.security.Principal;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.data.web.PagedModel;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.PostMapping;

import br.com.igrejabatistaimagem.consolidacao.dto.request.AtualizarStatusAtendimentoRequest;
import br.com.igrejabatistaimagem.consolidacao.dto.response.AtendimentoResponse;
import br.com.igrejabatistaimagem.consolidacao.enums.StatusAtendimento;
import br.com.igrejabatistaimagem.consolidacao.service.AtendimentoService;
import br.com.igrejabatistaimagem.consolidacao.service.PrimeiroDisparoService;

@RestController
@RequestMapping("/api/v1/atendimentos")
@RequiredArgsConstructor
public class AtendimentoController {

    private final AtendimentoService atendimentoService;
    private final PrimeiroDisparoService primeiroDisparoService;

    @GetMapping
    public PagedModel<AtendimentoResponse> listar(@RequestParam(required = false) StatusAtendimento status,
            @PageableDefault(sort = {"criadoEm", "id"}, direction = Sort.Direction.DESC) Pageable pagina) {
        return new PagedModel<>(atendimentoService.listar(status, pagina));
    }

    @GetMapping("/{id}")
    public AtendimentoResponse buscarPorId(@PathVariable UUID id) {
        return atendimentoService.buscarPorId(id);
    }

    @PatchMapping("/{id}/status")
    public AtendimentoResponse alterarStatus(@PathVariable UUID id,
            @Valid @RequestBody AtualizarStatusAtendimentoRequest requisicao, Principal principal) {
        UUID responsavelId = principal == null ? null : UUID.fromString(principal.getName());
        return atendimentoService.alterarStatus(id, requisicao.status(), requisicao.motivo(),
                responsavelId);
    }

    @PostMapping("/{id}/iniciar-manualmente")
    public AtendimentoResponse iniciarManualmente(@PathVariable UUID id, Principal principal) {
        return atendimentoService.iniciarManualmente(id, UUID.fromString(principal.getName()));
    }

    @PostMapping("/{id}/primeiro-disparo/nova-tentativa")
    public AtendimentoResponse solicitarNovaTentativa(@PathVariable UUID id, Principal principal) {
        primeiroDisparoService.solicitarNovaTentativa(id, UUID.fromString(principal.getName()));
        return atendimentoService.buscarPorId(id);
    }
}
