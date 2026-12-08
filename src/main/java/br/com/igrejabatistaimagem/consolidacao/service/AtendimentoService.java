package br.com.igrejabatistaimagem.consolidacao.service;

import java.time.Instant;
import java.util.UUID;

import lombok.RequiredArgsConstructor;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import br.com.igrejabatistaimagem.consolidacao.dto.response.AtendimentoResponse;
import br.com.igrejabatistaimagem.consolidacao.enums.StatusAtendimento;
import br.com.igrejabatistaimagem.consolidacao.exception.AtendimentoConflitanteException;
import br.com.igrejabatistaimagem.consolidacao.exception.AtendimentoNaoEncontradoException;
import br.com.igrejabatistaimagem.consolidacao.mapper.AtendimentoMapper;
import br.com.igrejabatistaimagem.consolidacao.repository.AtendimentoRepository;
import br.com.igrejabatistaimagem.consolidacao.repository.FormularioRepository;
import br.com.igrejabatistaimagem.consolidacao.repository.TentativaPrimeiroDisparoRepository;
import br.com.igrejabatistaimagem.consolidacao.enums.StatusPrimeiroEnvio;
import br.com.igrejabatistaimagem.consolidacao.enums.StatusTriagem;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AtendimentoService {

    private final AtendimentoRepository atendimentos;
    private final AtendimentoMapper mapper;
    private final TentativaPrimeiroDisparoRepository tentativas;
    private final FormularioRepository formularios;
    private final NormalizadorTelefone normalizadorTelefone;
    private final EventoWhatsappService eventosWhatsapp;

    public Page<AtendimentoResponse> listar(StatusAtendimento status, Pageable pagina) {
        var registros = status == null ? atendimentos.findAll(pagina) : atendimentos.findAllByStatus(status, pagina);
        return registros.map(this::paraResposta);
    }

    public AtendimentoResponse buscarPorId(UUID id) {
        return atendimentos.findById(id).map(this::paraResposta)
                .orElseThrow(AtendimentoNaoEncontradoException::new);
    }

    @Transactional
    public AtendimentoResponse alterarStatus(UUID id, StatusAtendimento novoStatus, String motivo, UUID responsavelId) {
        var atendimento = atendimentos.buscarPorIdParaAtualizar(id)
                .orElseThrow(AtendimentoNaoEncontradoException::new);

        boolean terminal = novoStatus == StatusAtendimento.CONCLUIDO || novoStatus == StatusAtendimento.ENCERRADO;
        if (!terminal && motivo != null && !motivo.isBlank()) {
            throw new AtendimentoConflitanteException("Motivo é permitido somente na finalização.");
        }
        if (novoStatus == StatusAtendimento.EM_ATENDIMENTO) {
            if (atendimento.getEncerradoEm() != null
                    || atendimento.getStatus() == StatusAtendimento.CONCLUIDO
                    || atendimento.getStatus() == StatusAtendimento.ENCERRADO) {
                throw new AtendimentoConflitanteException("O atendimento já foi finalizado.");
            }
            if (atendimento.isIniciadoManualmente()) return paraResposta(atendimento);
            if (responsavelId == null) {
                throw new AtendimentoConflitanteException("Responsável autenticado é obrigatório.");
            }
            if (atendimento.getContato().getNome().isBlank()
                    || !telefoneValido(atendimento.getContato().getTelefone())) {
                throw new AtendimentoConflitanteException("O contato não tem dados utilizáveis para atendimento.");
            }
            try {
                atendimento.iniciarManualmente(responsavelId, Instant.now());
            } catch (IllegalStateException excecao) {
                throw new AtendimentoConflitanteException(excecao.getMessage());
            }
            return paraResposta(atendimento);
        }
        if (atendimento.getStatus() == novoStatus) {
            return paraResposta(atendimento);
        }
        if (atendimento.getEncerradoEm() != null) {
            throw new AtendimentoConflitanteException("O atendimento já foi finalizado.");
        }
        if (novoStatus == StatusAtendimento.AGUARDANDO_CONTATO
                || novoStatus == StatusAtendimento.AGUARDANDO_ENTREGA
                || novoStatus == StatusAtendimento.AGUARDANDO_RESPOSTA) {
            throw new AtendimentoConflitanteException("Esse status é controlado pelo primeiro disparo.");
        }

        atendimento.alterarStatus(novoStatus, Instant.now());
        if (terminal && motivo != null && !motivo.isBlank()) {
            atendimento.registrarMotivoFinalizacao(motivo.strip());
        }
        return paraResposta(atendimento);
    }

    @Transactional
    public AtendimentoResponse iniciarManualmente(UUID id, UUID responsavelId) {
        var atendimento = atendimentos.buscarPorIdParaAtualizar(id)
                .orElseThrow(AtendimentoNaoEncontradoException::new);
        var contato = atendimento.getContato();
        if (contato.getNome().isBlank() || !telefoneValido(contato.getTelefone())) {
            throw new AtendimentoConflitanteException("O contato não tem dados utilizáveis para atendimento.");
        }
        if (atendimento.getStatus() == StatusAtendimento.EM_ATENDIMENTO && atendimento.isIniciadoManualmente()) {
            return paraResposta(atendimento);
        }
        try {
            atendimento.iniciarManualmente(responsavelId, Instant.now());
        } catch (IllegalStateException excecao) {
            throw new AtendimentoConflitanteException(excecao.getMessage());
        }
        return paraResposta(atendimento);
    }

    public AtendimentoResponse paraRespostaHistorico(
            br.com.igrejabatistaimagem.consolidacao.entity.Atendimento atendimento) {
        return paraResposta(atendimento);
    }

    private AtendimentoResponse paraResposta(br.com.igrejabatistaimagem.consolidacao.entity.Atendimento atendimento) {
        var contato = atendimento.getContato();
        var historicoTentativas = tentativas.findAllByContatoIdOrderByIniciadoEmAsc(contato.getId());
        var ultimaTentativa = historicoTentativas.isEmpty() ? null : historicoTentativas.getLast();
        String motivo = null;
        if (!contato.isAutorizacaoContato()) motivo = "Contato sem autorização registrada.";
        else if (atendimento.getStatus() == StatusAtendimento.CONCLUIDO
                || atendimento.getStatus() == StatusAtendimento.ENCERRADO) motivo = "Atendimento finalizado.";
        else if (atendimento.isIniciadoManualmente()
                || atendimentos.listarHistoricoPorContato(contato.getId()).stream()
                        .anyMatch(br.com.igrejabatistaimagem.consolidacao.entity.Atendimento::isIniciadoManualmente)) {
            motivo = "Acompanhamento manual já iniciado.";
        }
        else if (atendimento.isNovaTentativaSolicitada()) {
            motivo = "A nova tentativa já foi solicitada.";
        }
        else if (contato.getNome().isBlank() || !telefoneValido(contato.getTelefone())) {
            motivo = "Os dados do contato não são válidos.";
        }
        else if (historicoTentativas.stream()
                .anyMatch(t -> t.getStatus() == StatusPrimeiroEnvio.EM_ENVIO)) motivo = "Há um disparo em processamento.";
        else if (ultimaTentativa == null || ultimaTentativa.getStatus() != StatusPrimeiroEnvio.FALHA
                || !atendimento.getId().equals(ultimaTentativa.getAtendimento().getId())
                || atendimento.getStatusPrimeiroEnvio() != StatusPrimeiroEnvio.FALHA) {
            motivo = "Não há falha confirmada para reenvio.";
        }
        else if (atendimento.getPrimeiraEntregaEm() != null || atendimento.getPrimeiraLeituraEm() != null
                || atendimento.getPrimeiraRespostaEm() != null
                || historicoTentativas.stream().anyMatch(t -> t.getStatus() == StatusPrimeiroEnvio.ENTREGUE
                        || t.getStatus() == StatusPrimeiroEnvio.LIDO)
                || historicoTentativas.stream().filter(t -> t.getMetaMessageId() != null)
                        .anyMatch(t -> eventosWhatsapp.possuiConfirmacaoEntregaOuLeitura(t.getMetaMessageId()))
                || atendimentos.listarHistoricoPorContato(contato.getId()).stream()
                        .anyMatch(a -> a.getPrimeiraRespostaEm() != null)) {
            motivo = "Há confirmação anterior de entrega, leitura ou resposta.";
        } else if (formularios.existsByAtendimentoIdAndStatusTriagemIn(atendimento.getId(),
                java.util.List.of(StatusTriagem.PENDENTE, StatusTriagem.DADOS_INSUFICIENTES,
                        StatusTriagem.NUMERO_INCORRETO, StatusTriagem.TELEFONE_EM_USO,
                        StatusTriagem.DECISAO_AUSENTE, StatusTriagem.DECISAO_INVALIDA))) {
            motivo = "Há formulário com pendência de triagem.";
        } else if (!ClassificadorFalhasWhatsapp.permiteReenvio(ultimaTentativa.getCodigoFalha())) {
            motivo = ClassificadorFalhasWhatsapp.motivoBloqueioReenvio(ultimaTentativa.getCodigoFalha());
        }
        return mapper.paraResposta(atendimento, motivo == null);
    }

    private boolean telefoneValido(String telefone) {
        try {
            normalizadorTelefone.normalizar(telefone);
            return true;
        } catch (br.com.igrejabatistaimagem.consolidacao.exception.TelefoneInvalidoException excecao) {
            return false;
        }
    }
}
