package br.com.igrejabatistaimagem.consolidacao.mapper;

import org.springframework.stereotype.Component;

import br.com.igrejabatistaimagem.consolidacao.dto.response.ContatoResponse;
import br.com.igrejabatistaimagem.consolidacao.entity.Contato;

@Component
public class ContatoMapper {

    public ContatoResponse paraResposta(Contato contato) {
        return new ContatoResponse(
                contato.getId(),
                contato.getNome(),
                contato.getTelefone(),
                contato.getIdade(),
                contato.getBairro(),
                contato.isAutorizacaoContato(),
                contato.getOrigemCadastro(),
                contato.getCriadoEm(),
                contato.getAtualizadoEm());
    }
}
