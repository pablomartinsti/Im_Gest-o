package br.com.igrejabatistaimagem.consolidacao.controller;

import java.util.UUID;
import java.security.Principal;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.data.web.PagedModel;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import br.com.igrejabatistaimagem.consolidacao.dto.request.ContatoRequest;
import br.com.igrejabatistaimagem.consolidacao.dto.response.ContatoResponse;
import br.com.igrejabatistaimagem.consolidacao.service.ContatoService;

@RestController
@RequestMapping(ContatoController.CAMINHO)
@RequiredArgsConstructor
public class ContatoController {

    static final String CAMINHO = "/api/v1/contatos";

    private final ContatoService contatoService;

    @GetMapping
    public PagedModel<ContatoResponse> listar(@RequestParam(required = false) String nome,
            @RequestParam(required = false) String telefone,
            @PageableDefault(sort = {"nome", "id"}) Pageable pagina) {
        for (var ordem : pagina.getSort()) {
            if (!ordem.getProperty().equals("nome") && !ordem.getProperty().equals("telefone")
                    && !ordem.getProperty().equals("id") && !ordem.getProperty().equals("criadoEm")
                    && !ordem.getProperty().equals("atualizadoEm")) {
                throw new org.springframework.web.server.ResponseStatusException(
                        org.springframework.http.HttpStatus.BAD_REQUEST, "Parâmetro de ordenação inválido.");
            }
        }
        var ordenacao = pagina.getSort();
        if (ordenacao.getOrderFor("id") == null) {
            pagina = PageRequest.of(pagina.getPageNumber(), pagina.getPageSize(), ordenacao.and(Sort.by("id")));
        }
        return new PagedModel<>(contatoService.listar(nome, telefone, pagina));
    }

    @GetMapping("/{id}")
    public ContatoResponse buscarPorId(@PathVariable UUID id) {
        return contatoService.buscarPorId(id);
    }

    @GetMapping("/{id}/atendimentos")
    public java.util.List<br.com.igrejabatistaimagem.consolidacao.dto.response.AtendimentoResponse> listarAtendimentos(
            @PathVariable UUID id) {
        return contatoService.listarAtendimentos(id);
    }

    @GetMapping("/{id}/primeiro-disparo/tentativas")
    public java.util.List<br.com.igrejabatistaimagem.consolidacao.dto.response.TentativaPrimeiroDisparoResponse>
            listarTentativasPrimeiroDisparo(@PathVariable UUID id) {
        return contatoService.listarTentativasPrimeiroDisparo(id);
    }

    @GetMapping("/por-telefone")
    public ContatoResponse buscarPorTelefone(@RequestParam String telefone) {
        return contatoService.buscarPorTelefone(telefone);
    }

    @PutMapping("/{id}")
    public ContatoResponse atualizar(@PathVariable UUID id, @Valid @RequestBody ContatoRequest dados,
            Principal principal) {
        return contatoService.atualizar(id, dados, UUID.fromString(principal.getName()));
    }
}
