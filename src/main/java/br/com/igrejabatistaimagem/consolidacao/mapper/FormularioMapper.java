package br.com.igrejabatistaimagem.consolidacao.mapper;

import java.util.UUID;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Component;

import tools.jackson.databind.json.JsonMapper;

import br.com.igrejabatistaimagem.consolidacao.dto.response.FormularioResponse;
import br.com.igrejabatistaimagem.consolidacao.entity.Formulario;
import br.com.igrejabatistaimagem.consolidacao.enums.StatusAtendimento;

@Component
@RequiredArgsConstructor
public class FormularioMapper {

    private final JsonMapper jsonMapper;

    public FormularioResponse paraResposta(Formulario formulario) {
        var contato = formulario.getContato();
        var atendimento = formulario.getAtendimento();
        UUID atendimentoAtivoId = atendimento != null
                && atendimento.getStatus() != StatusAtendimento.CONCLUIDO
                && atendimento.getStatus() != StatusAtendimento.ENCERRADO
                        ? atendimento.getId()
                        : null;
        return new FormularioResponse(
                formulario.getId(),
                jsonMapper.readTree(formulario.getDadosOriginais()),
                formulario.getDadosCorrigidos() == null ? null : jsonMapper.readTree(formulario.getDadosCorrigidos()),
                formulario.getStatusTriagem(),
                contato == null ? null : contato.getId(),
                formulario.getImportadoEm(),
                formulario.getDataOriginal(),
                formulario.getOrigemId(),
                formulario.getTipoDecisao(),
                formulario.isAutorizacaoContato(),
                formulario.isRecorrente(),
                atendimento == null ? null : atendimento.getId(),
                atendimentoAtivoId);
    }
}
