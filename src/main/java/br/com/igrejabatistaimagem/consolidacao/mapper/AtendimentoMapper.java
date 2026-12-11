package br.com.igrejabatistaimagem.consolidacao.mapper;

import org.springframework.stereotype.Component;
import java.util.List;
import br.com.igrejabatistaimagem.consolidacao.dto.response.FormularioAtendimentoResponse;

import br.com.igrejabatistaimagem.consolidacao.dto.response.AtendimentoResponse;
import br.com.igrejabatistaimagem.consolidacao.entity.Atendimento;
import br.com.igrejabatistaimagem.consolidacao.enums.StatusPrimeiroEnvio;
import br.com.igrejabatistaimagem.consolidacao.service.ClassificadorFalhasWhatsapp;

@Component
public class AtendimentoMapper {

    public AtendimentoResponse paraResposta(Atendimento atendimento,
            List<FormularioAtendimentoResponse> formularios) {

        var contato = atendimento.getContato();
        boolean falhou = atendimento.getStatusPrimeiroEnvio() == StatusPrimeiroEnvio.FALHA;
        String codigoFalha = falhou ? atendimento.getCodigoFalha() : null;

        return new AtendimentoResponse(
                atendimento.getId(),
                contato.getId(),
                contato.getNome(),
                contato.getTelefone(),
                atendimento.getStatus(),
                atendimento.getStatusPrimeiroEnvio(),
                falhou ? ClassificadorFalhasWhatsapp.descricaoSimplificada(codigoFalha) : null,
                falhou ? ClassificadorFalhasWhatsapp.orientacao(codigoFalha) : null,
                atendimento.getCriadoEm(),
                atendimento.getAtualizadoEm(),
                atendimento.getAceitoEm(),
                atendimento.getPrimeiroEnvioEm(),
                atendimento.getPrimeiraEntregaEm(),
                atendimento.getPrimeiraLeituraEm(),
                atendimento.getPrimeiraRespostaEm(),
                atendimento.getEncerradoEm(), atendimento.getMotivoFinalizacao(),
                atendimento.isIniciadoManualmente(), atendimento.getIniciadoManualmenteEm(),
                atendimento.getIniciadoManualmentePor(), atendimento.getIniciadoManualmenteMotivo(),
                atendimento.getFinalizadoPor(), formularios);
    }
}
