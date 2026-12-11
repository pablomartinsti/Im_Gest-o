package br.com.igrejabatistaimagem.consolidacao.controller;

import java.io.IOException;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import java.security.Principal;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.data.web.PagedModel;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import br.com.igrejabatistaimagem.consolidacao.dto.request.AtivaRequest;
import br.com.igrejabatistaimagem.consolidacao.dto.request.NomeOrigemRequest;
import br.com.igrejabatistaimagem.consolidacao.dto.request.FormularioRequest;
import br.com.igrejabatistaimagem.consolidacao.dto.request.CorrigirFormularioRequest;
import br.com.igrejabatistaimagem.consolidacao.dto.request.OrigemFormularioRequest;
import br.com.igrejabatistaimagem.consolidacao.dto.response.FormularioRecebidoResponse;
import br.com.igrejabatistaimagem.consolidacao.dto.response.FormularioResponse;
import br.com.igrejabatistaimagem.consolidacao.dto.response.ImportacaoFormularioResponse;
import br.com.igrejabatistaimagem.consolidacao.dto.response.OrigemFormularioResponse;
import br.com.igrejabatistaimagem.consolidacao.enums.StatusTriagem;
import br.com.igrejabatistaimagem.consolidacao.enums.TipoOrigemFormulario;
import br.com.igrejabatistaimagem.consolidacao.exception.ArquivoFormularioInvalidoException;
import br.com.igrejabatistaimagem.consolidacao.service.FormularioService;
import br.com.igrejabatistaimagem.consolidacao.service.OrigemFormularioService;

@RestController
@RequestMapping(FormularioController.CAMINHO)
@RequiredArgsConstructor
public class FormularioController {

    static final String CAMINHO = "/api/v1/formularios";

    private final FormularioService formularioService;
    private final OrigemFormularioService origemFormularioService;

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<FormularioRecebidoResponse> receber(@Valid @RequestBody FormularioRequest requisicao) {
        var formulario = formularioService.receber(requisicao);
        return ResponseEntity.created(URI.create(CAMINHO + "/" + formulario.id()))
                .body(new FormularioRecebidoResponse(formulario.id()));
    }

    @GetMapping("/origens")
    public List<OrigemFormularioResponse> listarOrigens(@RequestParam(required = false) TipoOrigemFormulario tipo) {
        return origemFormularioService.listar(tipo);
    }

    @GetMapping("/origens/{id}")
    public OrigemFormularioResponse buscarOrigemPorId(@PathVariable UUID id) {
        return origemFormularioService.buscarPorId(id);
    }

    @PostMapping(path = "/origens", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<OrigemFormularioResponse> cadastrarOrigem(@Valid @RequestBody OrigemFormularioRequest requisicao,
            Principal principal) {
        var origem = origemFormularioService.cadastrar(requisicao, UUID.fromString(principal.getName()));
        return ResponseEntity.created(URI.create(CAMINHO + "/origens/" + origem.id())).body(origem);
    }

    @PostMapping(path = "/importacoes", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ImportacaoFormularioResponse importar(@RequestParam("arquivo") MultipartFile arquivo) {
        try (var planilha = arquivo.getInputStream()) {
            return formularioService.importar(planilha);
        } catch (IOException excecao) {
            throw new ArquivoFormularioInvalidoException("Não foi possível ler o arquivo Excel.");
        }
    }

    @GetMapping("/origens/administracao")
    public List<OrigemFormularioResponse> listarTodasOrigens() {
        return origemFormularioService.listarTodas();
    }

    @PatchMapping("/origens/{id}/ativa")
    public OrigemFormularioResponse alterarAtiva(@PathVariable UUID id,
            @Valid @RequestBody AtivaRequest requisicao, Principal principal) {
        return origemFormularioService.alterarAtiva(id, requisicao.ativa(), UUID.fromString(principal.getName()));
    }

    @PatchMapping("/origens/{id}/nome")
    public OrigemFormularioResponse alterarNome(@PathVariable UUID id, @Valid @RequestBody NomeOrigemRequest requisicao,
            Principal principal) {
        return origemFormularioService.alterarNome(id, requisicao.nome(), UUID.fromString(principal.getName()));
    }

    @GetMapping
    public PagedModel<FormularioResponse> listar(
            @RequestParam(required = false) StatusTriagem status,
            @PageableDefault(sort = "importadoEm", direction = Sort.Direction.DESC) Pageable pagina) {
        for (var ordem : pagina.getSort()) {
            if (!java.util.Set.of("importadoEm", "dataOriginal", "statusTriagem", "id").contains(ordem.getProperty())) {
                throw new org.springframework.web.server.ResponseStatusException(
                        org.springframework.http.HttpStatus.BAD_REQUEST, "Parâmetro de ordenação inválido.");
            }
        }
        var ordenacao = pagina.getSort();
        if (ordenacao.getOrderFor("id") == null) {
            pagina = PageRequest.of(pagina.getPageNumber(), pagina.getPageSize(), ordenacao.and(Sort.by("id")));
        }
        return new PagedModel<>(formularioService.listar(status, pagina));
    }

    @GetMapping("/{id}")
    public FormularioResponse buscarPorId(@PathVariable UUID id) {
        return formularioService.buscarPorId(id);
    }

    @PatchMapping("/{id}/corrigir")
    public FormularioResponse corrigir(@PathVariable UUID id,
            @Valid @RequestBody CorrigirFormularioRequest requisicao, Principal principal) {
        return formularioService.corrigir(id, requisicao, UUID.fromString(principal.getName()));
    }

    @PostMapping("/{id}/reprocessar")
    public FormularioResponse reprocessar(@PathVariable UUID id) {
        return formularioService.reprocessar(id);
    }
}
