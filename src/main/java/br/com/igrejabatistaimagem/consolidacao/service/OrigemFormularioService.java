package br.com.igrejabatistaimagem.consolidacao.service;

import java.util.List;
import java.util.UUID;

import lombok.RequiredArgsConstructor;

import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import br.com.igrejabatistaimagem.consolidacao.dto.request.OrigemFormularioRequest;
import br.com.igrejabatistaimagem.consolidacao.dto.response.OrigemFormularioResponse;
import br.com.igrejabatistaimagem.consolidacao.entity.OrigemFormulario;
import br.com.igrejabatistaimagem.consolidacao.enums.TipoOrigemFormulario;
import br.com.igrejabatistaimagem.consolidacao.exception.OrigemFormularioDuplicadaException;
import br.com.igrejabatistaimagem.consolidacao.exception.OrigemFormularioInvalidaException;
import br.com.igrejabatistaimagem.consolidacao.exception.OrigemFormularioNaoEncontradaException;
import br.com.igrejabatistaimagem.consolidacao.repository.OrigemFormularioRepository;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class OrigemFormularioService {

    private static final String RESTRICAO_ORIGEM_UNICA = "uq_origens_formulario_tipo_nome";

    private final OrigemFormularioRepository origens;

    @Transactional
    public OrigemFormularioResponse cadastrar(OrigemFormularioRequest requisicao, UUID responsavelId) {
        var origem = new OrigemFormulario(requisicao.nome().strip(), requisicao.tipo(), origens.buscarMaiorOrdem() + 1);
        try {
            origens.saveAndFlush(origem);
            return paraResposta(origem);
        } catch (DataIntegrityViolationException excecao) {
            if (excecao.getCause() instanceof ConstraintViolationException violacao
                    && (RESTRICAO_ORIGEM_UNICA.equals(violacao.getConstraintName())
                    || "uq_origens_formulario_tipo_nome_normalizado".equals(violacao.getConstraintName()))) {
                throw new OrigemFormularioDuplicadaException();
            }
            throw excecao;
        }
    }

    public List<OrigemFormularioResponse> listar(TipoOrigemFormulario tipo) {
        var registros = tipo == null ? origens.findAllByAtivaTrueOrderByOrdemAscNomeAsc()
                : origens.findAllByTipoAndAtivaTrueOrderByOrdemAscNomeAsc(tipo);
        return registros.stream().map(OrigemFormularioService::paraResposta).toList();
    }

    public OrigemFormularioResponse buscarPorId(UUID id) {
        return origens.findById(id).map(OrigemFormularioService::paraResposta)
                .orElseThrow(OrigemFormularioNaoEncontradaException::new);
    }

    public OrigemFormulario buscarParaFormulario(UUID id) {
        if (id == null) throw new OrigemFormularioInvalidaException();
        return origens.buscarParaUso(id).filter(OrigemFormulario::isAtiva)
                .orElseThrow(OrigemFormularioInvalidaException::new);
    }

    public List<OrigemFormularioResponse> listarTodas() {
        return origens.findAllByOrderByOrdemAscNomeAsc().stream().map(OrigemFormularioService::paraResposta).toList();
    }

    public java.util.Optional<OrigemFormulario> localizarCultoAtivo(String nome) {
        if (nome == null || nome.isBlank()) return java.util.Optional.empty();
        String busca = normalizarNome(nome);
        var candidatos = origens.listarCandidatosImportacao(TipoOrigemFormulario.CULTO).stream()
                .filter(o -> normalizarNome(o.nome()).equals(busca)).toList();
        if (candidatos.size() != 1) return java.util.Optional.empty();
        return origens.buscarParaUso(candidatos.getFirst().id())
                .filter(o -> o.isAtiva() && o.getTipo() == TipoOrigemFormulario.CULTO
                        && normalizarNome(o.getNome()).equals(busca));
    }

    private static String normalizarNome(String nome) {
        return java.text.Normalizer.normalize(nome, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}+", "")
                .toLowerCase(java.util.Locale.ROOT).strip().replaceAll("\\s+", " ");
    }

    @Transactional
    public OrigemFormularioResponse alterarAtiva(UUID id, boolean ativa, UUID responsavelId) {
        var origem = origens.buscarParaAlteracao(id).orElseThrow(OrigemFormularioNaoEncontradaException::new);
        if (origem.isAtiva() == ativa) return paraResposta(origem);
        origem.alterarAtiva(ativa);
        return paraResposta(origem);
    }

    @Transactional
    public OrigemFormularioResponse alterarNome(UUID id, String nome, UUID responsavelId) {
        var origem = origens.buscarParaAlteracao(id).orElseThrow(OrigemFormularioNaoEncontradaException::new);
        nome = nome.strip();
        if (origem.getNome().equals(nome)) return paraResposta(origem);
        origem.alterarNome(nome);
        try {
            origens.flush();
        } catch (DataIntegrityViolationException ex) {
            if (ex.getCause() instanceof ConstraintViolationException violacao
                    && (RESTRICAO_ORIGEM_UNICA.equals(violacao.getConstraintName())
                    || "uq_origens_formulario_tipo_nome_normalizado".equals(violacao.getConstraintName()))) {
                throw new OrigemFormularioDuplicadaException();
            }
            throw ex;
        }
        return paraResposta(origem);
    }

    private static OrigemFormularioResponse paraResposta(OrigemFormulario origem) {
        return new OrigemFormularioResponse(origem.getId(), origem.getNome(), origem.getTipo(), origem.isAtiva());
    }
}
