package br.com.igrejabatistaimagem.consolidacao.service;

import java.util.UUID;

import lombok.RequiredArgsConstructor;

import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import br.com.igrejabatistaimagem.consolidacao.dto.request.ContatoRequest;
import br.com.igrejabatistaimagem.consolidacao.dto.response.ContatoResponse;
import br.com.igrejabatistaimagem.consolidacao.entity.Contato;
import br.com.igrejabatistaimagem.consolidacao.entity.TentativaPrimeiroDisparo;
import br.com.igrejabatistaimagem.consolidacao.enums.StatusPrimeiroEnvio;
import br.com.igrejabatistaimagem.consolidacao.exception.ContatoNaoEncontradoException;
import br.com.igrejabatistaimagem.consolidacao.exception.TelefoneEmUsoException;
import br.com.igrejabatistaimagem.consolidacao.mapper.ContatoMapper;
import br.com.igrejabatistaimagem.consolidacao.repository.ContatoRepository;
import br.com.igrejabatistaimagem.consolidacao.repository.AtendimentoRepository;
import br.com.igrejabatistaimagem.consolidacao.repository.TentativaPrimeiroDisparoRepository;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.json.JsonMapper;
import br.com.igrejabatistaimagem.consolidacao.dto.response.AtendimentoResponse;
import br.com.igrejabatistaimagem.consolidacao.dto.response.TentativaPrimeiroDisparoResponse;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ContatoService {

    private static final String RESTRICAO_TELEFONE_UNICO = "uq_contatos_telefone";

    private final ContatoRepository contatoRepository;
    private final NormalizadorTelefone normalizadorTelefone;
    private final ContatoMapper contatoMapper;
    private final AtendimentoRepository atendimentos;
    private final AtendimentoService atendimentoService;
    private final TentativaPrimeiroDisparoRepository tentativas;
    private final JdbcClient jdbc;
    private final JsonMapper jsonMapper;

    @Transactional
    public ContatoResponse cadastrar(ContatoRequest dados) {
        var contato = new Contato(
                dados.nome().strip(),
                normalizadorTelefone.normalizar(dados.telefone()),
                dados.idade(),
                normalizarBairro(dados.bairro()),
                Boolean.TRUE.equals(dados.autorizacaoContato()),
                br.com.igrejabatistaimagem.consolidacao.enums.OrigemCadastroContato.MANUAL);
        return salvar(contato);
    }

    public Page<ContatoResponse> listar(Pageable pagina) {
        return contatoRepository.findAll(pagina).map(contatoMapper::paraResposta);
    }

    public ContatoResponse buscarPorId(UUID id) {
        return contatoMapper.paraResposta(obterPorId(id));
    }

    public java.util.List<AtendimentoResponse> listarAtendimentos(UUID contatoId) {
        obterPorId(contatoId);
        return atendimentos.listarHistoricoPorContato(contatoId).stream()
                .map(atendimentoService::paraRespostaHistorico)
                .toList();
    }

    public java.util.List<TentativaPrimeiroDisparoResponse> listarTentativasPrimeiroDisparo(UUID contatoId) {
        obterPorId(contatoId);
        var historico = tentativas.findAllByContatoIdOrderByIniciadoEmAsc(contatoId);
        var ultimaTentativa = historico.isEmpty() ? null : historico.getLast();
        return historico.stream()
                .map(tentativa -> paraRespostaTentativa(tentativa, tentativa == ultimaTentativa))
                .toList();
    }

    private TentativaPrimeiroDisparoResponse paraRespostaTentativa(
            TentativaPrimeiroDisparo tentativa, boolean ultimaTentativa) {
        boolean houveFalha = tentativa.getStatus() == StatusPrimeiroEnvio.FALHA;
        boolean permiteNovoDisparo = houveFalha && ultimaTentativa
                && atendimentoService.paraRespostaHistorico(tentativa.getAtendimento()).permiteNovoDisparo();
        return new TentativaPrimeiroDisparoResponse(
                tentativa.getId(), tentativa.getAtendimento().getId(), tentativa.getStatus(),
                houveFalha ? ClassificadorFalhasWhatsapp.descricaoSimplificada(tentativa.getCodigoFalha())
                        : null,
                houveFalha ? ClassificadorFalhasWhatsapp.orientacao(tentativa.getCodigoFalha()) : null,
                permiteNovoDisparo,
                tentativa.getIniciadoEm(), tentativa.getConcluidoEm(), tentativa.getFalhouEm());
    }

    public ContatoResponse buscarPorTelefone(String telefone) {
        return contatoRepository.findByTelefone(normalizadorTelefone.normalizar(telefone))
                .map(contatoMapper::paraResposta)
                .orElseThrow(ContatoNaoEncontradoException::new);
    }

    @Transactional
    public ContatoResponse atualizar(UUID id, ContatoRequest dados) {
        return atualizar(id, dados, null);
    }

    @Transactional
    public ContatoResponse atualizar(UUID id, ContatoRequest dados, UUID responsavelId) {
        var contato = obterPorId(id);
        var telefone = normalizadorTelefone.normalizar(dados.telefone());
        if (responsavelId != null) {
            var anterior = new java.util.LinkedHashMap<String, Object>();
            anterior.put("nome", contato.getNome());
            anterior.put("telefone", contato.getTelefone());
            anterior.put("idade", contato.getIdade());
            anterior.put("bairro", contato.getBairro());
            anterior.put("autorizacaoContato", contato.isAutorizacaoContato());
            var novos = new java.util.LinkedHashMap<String, Object>();
            novos.put("nome", dados.nome().strip());
            novos.put("telefone", telefone);
            novos.put("idade", dados.idade());
            novos.put("bairro", normalizarBairro(dados.bairro()));
            novos.put("autorizacaoContato", dados.autorizacaoContato() == null
                    ? contato.isAutorizacaoContato() : dados.autorizacaoContato());
            jdbc.sql("""
                    INSERT INTO historico_correcao_contato
                        (contato_id, dados_anteriores, dados_novos, responsavel_id)
                    VALUES (:contatoId, CAST(:anteriores AS jsonb), CAST(:novos AS jsonb), :responsavelId)
                    """).param("contatoId", id)
                    .param("anteriores", jsonMapper.writeValueAsString(anterior))
                    .param("novos", jsonMapper.writeValueAsString(novos))
                    .param("responsavelId", responsavelId)
                    .update();
        }

        contato.setNome(dados.nome().strip());
        contato.setTelefone(telefone);
        contato.setIdade(dados.idade());
        contato.setBairro(normalizarBairro(dados.bairro()));
        if (dados.autorizacaoContato() != null) {
            contato.alterarAutorizacaoContato(dados.autorizacaoContato());
        }
        return salvar(contato);
    }

    private Contato obterPorId(UUID id) {
        return contatoRepository.findById(id).orElseThrow(ContatoNaoEncontradoException::new);
    }

    private ContatoResponse salvar(Contato contato) {
        try {
            return contatoMapper.paraResposta(contatoRepository.saveAndFlush(contato));
        } catch (DataIntegrityViolationException exception) {
            if (exception.getCause() instanceof ConstraintViolationException violacao
                    && RESTRICAO_TELEFONE_UNICO.equals(violacao.getConstraintName())) {
                throw new TelefoneEmUsoException();
            }
            throw exception;
        }
    }

    private static String normalizarBairro(String bairro) {
        return StringUtils.hasText(bairro) ? bairro.strip() : null;
    }
}
