
package br.com.igrejabatistaimagem.consolidacao.service;

import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.Set;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import br.com.igrejabatistaimagem.consolidacao.dto.request.RespostaWhatsappRequest;
import br.com.igrejabatistaimagem.consolidacao.entity.Contato;
import br.com.igrejabatistaimagem.consolidacao.enums.TipoEventoWhatsapp;
import br.com.igrejabatistaimagem.consolidacao.exception.TelefoneInvalidoException;
import br.com.igrejabatistaimagem.consolidacao.repository.AtendimentoRepository;
import br.com.igrejabatistaimagem.consolidacao.repository.ContatoRepository;
import br.com.igrejabatistaimagem.consolidacao.repository.EventoWhatsappRepository;

@Service
@RequiredArgsConstructor
public class RespostaWhatsappService {

    private final EventoWhatsappRepository eventos;
    private final ValidadorNumeroWhatsapp numeroWhatsapp;
    private final AtendimentoRepository atendimentos;
    private final ContatoRepository contatos;
    private final NormalizadorTelefone normalizador;

    @Transactional
    public void receber(RespostaWhatsappRequest requisicao) {
        numeroWhatsapp.validar(requisicao.phoneNumberId());

        String mensagemId = requisicao.metaMessageId().strip();

        Instant ocorridoEm = Instant.ofEpochSecond(
                Long.parseLong(requisicao.timestamp()));

        String telefone = requisicao.telefone().strip();

        String numeroComercial =
                StringUtils.hasText(requisicao.phoneNumberId())
                        ? requisicao.phoneNumberId().strip()
                        : null;

        eventos.bloquearPorMensagem(mensagemId);
        if (eventos.existsByMetaMessageIdAndTipo(mensagemId, TipoEventoWhatsapp.RESPONDIDO)) {
            return;
        }

        int inseridos = eventos.inserirSeAusente(
                mensagemId,
                TipoEventoWhatsapp.RESPONDIDO.name(),
                ocorridoEm,
                telefone,
                numeroComercial,
                null,
                null,
                null,
                null
        );

        if (inseridos == 0) {
            return;
        }

        // Localiza e atualiza o atendimento
        localizarContato(telefone)
                .flatMap(contato ->
                        atendimentos.buscarPorContatoParaAtualizar(
                                contato.getId()))
                .ifPresent(atendimento -> {

                    Instant agora = Instant.now();

                    boolean aceita = atendimento.registrarResposta(
                            ocorridoEm, agora);

                    eventos
                        .findAllByMetaMessageIdAndProcessadoEmIsNullOrderByOcorridoEmAscIdAsc(
                                mensagemId)
                        .stream()
                        .filter(evento ->
                                evento.getTipo() ==
                                        TipoEventoWhatsapp.RESPONDIDO
                                && evento.getOcorridoEm()
                                        .equals(ocorridoEm))
                        .forEach(evento -> {
                            if (aceita) evento.vincularAtendimento(atendimento.getId());
                            evento.marcarProcessado(agora);
                        });
                });
    }

    // Localiza o contato pelo telefone normalizado
    private Optional<Contato> localizarContato(String telefone) {

        String digitos = telefone.startsWith("+")
                ? telefone.substring(1)
                : telefone;

        Set<String> candidatos = new LinkedHashSet<>();

        adicionarNormalizado(candidatos, "+" + digitos);

        // Trata números brasileiros sem o nono dígito
        if (digitos.matches("55[0-9]{2}[6-9][0-9]{7}")) {

            adicionarNormalizado(
                    candidatos,
                    "+" + digitos.substring(0, 4)
                        + "9" + digitos.substring(4)
            );
        }

        var encontrados = candidatos.stream()
                .map(contatos::findByTelefone)
                .flatMap(Optional::stream)
                .toList();

        // Evita associar a resposta ao contato errado
        return encontrados.size() == 1
                ? Optional.of(encontrados.getFirst())
                : Optional.empty();
    }

    private void adicionarNormalizado(
            Set<String> candidatos, String telefone) {

        try {
            candidatos.add(normalizador.normalizar(telefone));

        } catch (TelefoneInvalidoException excecao) {
            // Continua avaliando os demais formatos
        }
    }
}
