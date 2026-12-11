package br.com.igrejabatistaimagem.consolidacao.service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.domain.Sort;
import org.springframework.data.domain.PageRequest;
import jakarta.persistence.criteria.Join;
import org.springframework.web.server.ResponseStatusException;

import br.com.igrejabatistaimagem.consolidacao.dto.request.IniciarAtendimentoRequest;
import br.com.igrejabatistaimagem.consolidacao.dto.response.*;
import br.com.igrejabatistaimagem.consolidacao.entity.Atendimento;
import br.com.igrejabatistaimagem.consolidacao.enums.*;
import br.com.igrejabatistaimagem.consolidacao.exception.*;
import br.com.igrejabatistaimagem.consolidacao.mapper.AtendimentoMapper;
import br.com.igrejabatistaimagem.consolidacao.repository.*;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AtendimentoService {
    private static final ZoneId FUSO = ZoneId.of("America/Sao_Paulo");

    private final AtendimentoRepository atendimentos;
    private final ContatoRepository contatos;
    private final AtendimentoMapper mapper;
    private final TentativaPrimeiroDisparoRepository tentativas;
    private final NormalizadorTelefone normalizadorTelefone;
    private final JdbcClient jdbc;

    public Page<AtendimentoResponse> listar(String nome, String telefone, StatusAtendimento status,
            StatusPrimeiroEnvio statusPrimeiroEnvio, TipoOrigemFormulario tipo, UUID origemId,
            LocalDate inicio, LocalDate fim, Pageable pagina) {
        if (inicio != null && fim != null && fim.isBefore(inicio)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Período inválido.");
        }
        final String nomeFiltro = StringUtils.hasText(nome) ? nome.strip() : null;
        final String telefoneFiltro;
        if (StringUtils.hasText(telefone)) {
            telefoneFiltro = telefone.replaceAll("\\D", "");
            if (telefoneFiltro.isEmpty()) throw new TelefoneInvalidoException();
        } else telefoneFiltro = null;
        Specification<Atendimento> filtros = (root, query, builder) -> {
            java.util.ArrayList<jakarta.persistence.criteria.Predicate> predicados = new java.util.ArrayList<>();
            Join<Object, Object> contato = root.join("contato");
            if (StringUtils.hasText(nomeFiltro)) {
                predicados.add(builder.like(builder.lower(contato.get("nome")),
                        "%" + nomeFiltro.toLowerCase(java.util.Locale.ROOT) + "%"));
            }
            if (StringUtils.hasText(telefoneFiltro)) {
                predicados.add(builder.like(contato.get("telefone"), "%" + telefoneFiltro + "%"));
            }
            if (status != null) predicados.add(builder.equal(root.get("status"), status));
            if (statusPrimeiroEnvio != null) predicados.add(builder.equal(root.get("statusPrimeiroEnvio"), statusPrimeiroEnvio));
            if (inicio != null) predicados.add(builder.greaterThanOrEqualTo(root.get("criadoEm"),
                    inicio.atStartOfDay(FUSO).toInstant()));
            if (fim != null) predicados.add(builder.lessThan(root.get("criadoEm"),
                    fim.plusDays(1).atStartOfDay(FUSO).toInstant()));
            if (tipo != null || origemId != null) {
                jakarta.persistence.criteria.Subquery<UUID> formularios = query.subquery(UUID.class);
                jakarta.persistence.criteria.Root<br.com.igrejabatistaimagem.consolidacao.entity.Formulario> f =
                        formularios.from(br.com.igrejabatistaimagem.consolidacao.entity.Formulario.class);
                formularios.select(f.get("id"));
                java.util.ArrayList<jakarta.persistence.criteria.Predicate> vinculacao = new java.util.ArrayList<>();
                vinculacao.add(builder.equal(f.get("atendimento").get("id"), root.get("id")));
                if (origemId != null) vinculacao.add(builder.equal(f.get("origemId"), origemId));
                if (tipo != null) {
                    jakarta.persistence.criteria.Subquery<UUID> origens = query.subquery(UUID.class);
                    jakarta.persistence.criteria.Root<br.com.igrejabatistaimagem.consolidacao.entity.OrigemFormulario> o =
                            origens.from(br.com.igrejabatistaimagem.consolidacao.entity.OrigemFormulario.class);
                    origens.select(o.get("id"));
                    origens.where(builder.equal(o.get("tipo"), tipo));
                    vinculacao.add(f.get("origemId").in(origens));
                }
                formularios.where(builder.and(vinculacao.toArray(jakarta.persistence.criteria.Predicate[]::new)));
                predicados.add(builder.exists(formularios));
            }
            return predicados.isEmpty() ? builder.conjunction()
                    : builder.and(predicados.toArray(jakarta.persistence.criteria.Predicate[]::new));
        };
        java.util.List<Sort.Order> ordenacao = new java.util.ArrayList<>();
        pagina.getSort().forEach(ordem -> {
            String propriedade = switch (ordem.getProperty()) {
                case "nome" -> "contato.nome";
                case "telefone" -> "contato.telefone";
                default -> ordem.getProperty();
            };
            ordenacao.add(ordem.isAscending() ? Sort.Order.asc(propriedade) : Sort.Order.desc(propriedade));
        });
        if (ordenacao.stream().noneMatch(o -> o.getProperty().equals("id"))) {
            ordenacao.add(Sort.Order.desc("id"));
        }
        pagina = PageRequest.of(pagina.getPageNumber(), pagina.getPageSize(),
                ordenacao.isEmpty() ? Sort.unsorted() : Sort.by(ordenacao));
        return atendimentos.findAll(filtros, pagina)
                .map(this::paraResposta);
    }

    public AtendimentoResponse buscarPorId(UUID id) {
        return atendimentos.findById(id).map(this::paraResposta)
                .orElseThrow(AtendimentoNaoEncontradoException::new);
    }

    @Transactional
    public AtendimentoResponse alterarStatus(UUID id, StatusAtendimento status, String motivo, UUID responsavelId) {
        if (status != StatusAtendimento.CONCLUIDO && status != StatusAtendimento.ENCERRADO) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Informe CONCLUIDO ou ENCERRADO.");
        }
        if (status == StatusAtendimento.ENCERRADO && !StringUtils.hasText(motivo)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Informe o motivo do encerramento.");
        }
        var atendimento = bloquearContatoEAtendimento(id);
        Instant agora = Instant.now();
        motivo = StringUtils.hasText(motivo) ? motivo.strip() : null;
        try {
            atendimento.finalizar(status, motivo, responsavelId, agora);
        } catch (IllegalStateException ex) {
            throw new AtendimentoConflitanteException(ex.getMessage());
        }
        return paraResposta(atendimento);
    }

    @Transactional
    public AtendimentoResponse iniciarManualmente(UUID id, IniciarAtendimentoRequest requisicao, UUID responsavelId) {
        if (!Boolean.TRUE.equals(requisicao.confirmado()) || !StringUtils.hasText(requisicao.motivo())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Confirme o contato manual e informe o motivo.");
        }
        var atendimento = bloquearContatoEAtendimento(id);
        var contato = atendimento.getContato();
        if (!contato.isAutorizacaoContato()) {
            throw new AtendimentoConflitanteException("Não há autorização registrada para contato.");
        }
        if (tentativas.existsByContatoIdAndStatusIn(contato.getId(), List.of(StatusPrimeiroEnvio.EM_ENVIO))) {
            throw new AtendimentoConflitanteException("Há disparo em processamento ou resultado incerto não resolvido.");
        }
        if (contato.getNome().isBlank()) throw new AtendimentoConflitanteException("O contato não tem dados utilizáveis.");
        normalizadorTelefone.normalizar(contato.getTelefone());
        if (atendimento.getStatus() == StatusAtendimento.EM_ATENDIMENTO && atendimento.isIniciadoManualmente()) {
            return paraResposta(atendimento);
        }
        Instant agora = Instant.now();
        String motivo = requisicao.motivo().strip();
        try {
            atendimento.iniciarManualmente(responsavelId, motivo, agora);
        } catch (IllegalStateException ex) {
            throw new AtendimentoConflitanteException(ex.getMessage());
        }
        return paraResposta(atendimento);
    }

    private Atendimento bloquearContatoEAtendimento(UUID id) {
        UUID contatoId = atendimentos.buscarContatoId(id).orElseThrow(AtendimentoNaoEncontradoException::new);
        // Same order as the n8n reservation and form consolidation: contact, then attendance.
        contatos.buscarPorIdParaAtualizar(contatoId).orElseThrow(ContatoNaoEncontradoException::new);
        return atendimentos.buscarPorIdParaAtualizar(id).orElseThrow(AtendimentoNaoEncontradoException::new);
    }

    public AtendimentoResponse paraRespostaHistorico(Atendimento atendimento) {
        return paraResposta(atendimento);
    }

    private AtendimentoResponse paraResposta(Atendimento atendimento) {
        var formularios = jdbc.sql("""
                SELECT f.id, f.data_original, f.importado_em, f.tipo_decisao, f.status_triagem, f.recorrente,
                       o.id AS origem_id, o.nome AS origem_nome, o.tipo AS origem_tipo, o.ativa
                FROM formularios f JOIN origens_formulario o ON o.id = f.origem_id
                WHERE f.atendimento_id = :id ORDER BY f.importado_em, f.id
                """).param("id", atendimento.getId()).query((rs, n) -> new FormularioAtendimentoResponse(
                        rs.getObject("id", UUID.class),
                        rs.getTimestamp("data_original") == null ? null : rs.getTimestamp("data_original").toInstant(),
                        rs.getTimestamp("importado_em").toInstant(),
                        rs.getString("tipo_decisao") == null ? null : TipoDecisao.valueOf(rs.getString("tipo_decisao")),
                        StatusTriagem.valueOf(rs.getString("status_triagem")), rs.getBoolean("recorrente"),
                        new OrigemFormularioResponse(rs.getObject("origem_id", UUID.class), rs.getString("origem_nome"),
                                TipoOrigemFormulario.valueOf(rs.getString("origem_tipo")), rs.getBoolean("ativa")))).list();
        return mapper.paraResposta(atendimento, formularios);
    }
}
