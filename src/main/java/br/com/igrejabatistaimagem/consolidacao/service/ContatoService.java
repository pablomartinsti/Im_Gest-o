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
import org.springframework.data.jpa.domain.Specification;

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

    public Page<ContatoResponse> listar(String nome, String telefone, Pageable pagina) {
        final String nomeFiltro = StringUtils.hasText(nome) ? nome.strip() : null;
        final String telefoneFiltro;
        if (StringUtils.hasText(telefone)) {
            telefoneFiltro = telefone.replaceAll("\\D", "");
            if (telefoneFiltro.isEmpty()) throw new br.com.igrejabatistaimagem.consolidacao.exception.TelefoneInvalidoException();
        } else {
            telefoneFiltro = null;
        }
        Specification<Contato> filtros = (root, query, builder) -> {
            java.util.ArrayList<jakarta.persistence.criteria.Predicate> predicados = new java.util.ArrayList<>();
            if (StringUtils.hasText(nomeFiltro)) {
                predicados.add(builder.like(builder.lower(root.get("nome")),
                        "%" + nomeFiltro.toLowerCase(java.util.Locale.ROOT).replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%", '!'));
            }
            if (StringUtils.hasText(telefoneFiltro)) {
                predicados.add(builder.like(root.get("telefone"), "%" + telefoneFiltro + "%"));
            }
            return predicados.isEmpty() ? builder.conjunction()
                    : builder.and(predicados.toArray(jakarta.persistence.criteria.Predicate[]::new));
        };
        return contatoRepository.findAll(filtros, pagina).map(contatoMapper::paraResposta);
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
        return historico.stream()
                .map(this::paraRespostaTentativa)
                .toList();
    }

    private TentativaPrimeiroDisparoResponse paraRespostaTentativa(
            TentativaPrimeiroDisparo tentativa) {
        boolean houveFalha = tentativa.getFalhouEm() != null;
        return new TentativaPrimeiroDisparoResponse(
                tentativa.getId(), tentativa.getAtendimento().getId(), tentativa.getStatus(),
                houveFalha ? ClassificadorFalhasWhatsapp.descricaoSimplificada(tentativa.getCodigoFalha())
                        : null,
                houveFalha ? ClassificadorFalhasWhatsapp.orientacao(tentativa.getCodigoFalha()) : null,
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
        var contato = contatoRepository.buscarPorIdParaAtualizar(id).orElseThrow(ContatoNaoEncontradoException::new);
        var telefone = normalizadorTelefone.normalizar(dados.telefone());
        if (responsavelId != null) {
            var anterior = new java.util.LinkedHashMap<String, Object>();
            anterior.put("nome", contato.getNome());
            anterior.put("telefone", contato.getTelefone());
            anterior.put("autorizacaoContato", contato.isAutorizacaoContato());
            var novos = new java.util.LinkedHashMap<String, Object>();
            novos.put("nome", dados.nome().strip());
            novos.put("telefone", telefone);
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

}
