package br.com.igrejabatistaimagem.consolidacao.controller;

import java.net.URI;
import java.util.UUID;
import java.security.Principal;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.data.web.PagedModel;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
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

    @PostMapping
    public ResponseEntity<ContatoResponse> cadastrar(@Valid @RequestBody ContatoRequest dados) {
        ContatoResponse contato = contatoService.cadastrar(dados);
        URI localizacao = URI.create(CAMINHO + "/" + contato.id());
        return ResponseEntity.created(localizacao).body(contato);
    }

    @GetMapping
    public PagedModel<ContatoResponse> listar(@PageableDefault(sort = {"nome", "id"}) Pageable pagina) {
        var ordenacao = pagina.getSort();
        if (ordenacao.getOrderFor("id") == null) {
            pagina = PageRequest.of(pagina.getPageNumber(), pagina.getPageSize(), ordenacao.and(Sort.by("id")));
        }
        return new PagedModel<>(contatoService.listar(pagina));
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
