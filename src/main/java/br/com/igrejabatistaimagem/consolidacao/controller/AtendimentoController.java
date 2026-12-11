package br.com.igrejabatistaimagem.consolidacao.controller;

import java.util.UUID;
import java.security.Principal;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;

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
import br.com.igrejabatistaimagem.consolidacao.dto.request.IniciarAtendimentoRequest;
import br.com.igrejabatistaimagem.consolidacao.dto.response.AtendimentoResponse;
import br.com.igrejabatistaimagem.consolidacao.enums.StatusAtendimento;
import br.com.igrejabatistaimagem.consolidacao.enums.StatusPrimeiroEnvio;
import br.com.igrejabatistaimagem.consolidacao.enums.TipoOrigemFormulario;
import br.com.igrejabatistaimagem.consolidacao.service.AtendimentoService;

@RestController
@RequestMapping("/api/v1/atendimentos")
@RequiredArgsConstructor
public class AtendimentoController {

    private final AtendimentoService atendimentoService;

    @GetMapping
    public PagedModel<AtendimentoResponse> listar(@RequestParam(required = false) String nome,
            @RequestParam(required = false) String telefone,
            @RequestParam(required = false) StatusAtendimento status,
            @RequestParam(required = false) StatusPrimeiroEnvio statusPrimeiroEnvio,
            @RequestParam(required = false) TipoOrigemFormulario tipo,
            @RequestParam(required = false) UUID origemId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate inicio,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fim,
            @PageableDefault(sort = {"criadoEm", "id"}, direction = Sort.Direction.DESC) Pageable pagina) {
        for (var ordem : pagina.getSort()) {
            if (!java.util.Set.of("criadoEm", "atualizadoEm", "id", "status", "statusPrimeiroEnvio",
                    "nome", "telefone").contains(ordem.getProperty())) {
                throw new org.springframework.web.server.ResponseStatusException(
                        org.springframework.http.HttpStatus.BAD_REQUEST, "Parâmetro de ordenação inválido.");
            }
        }
        return new PagedModel<>(atendimentoService.listar(nome, telefone, status, statusPrimeiroEnvio, tipo, origemId,
                inicio, fim, pagina));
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
    public AtendimentoResponse iniciarManualmente(@PathVariable UUID id,
            @Valid @RequestBody IniciarAtendimentoRequest requisicao, Principal principal) {
        return atendimentoService.iniciarManualmente(id, requisicao, UUID.fromString(principal.getName()));
    }
}
