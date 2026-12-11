package br.com.igrejabatistaimagem.consolidacao.mapper;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import br.com.igrejabatistaimagem.consolidacao.dto.response.ContatoResponse;
import br.com.igrejabatistaimagem.consolidacao.entity.Contato;

class ContatoMapperTests {

    private final ContatoMapper mapper = new ContatoMapper();

    @Test
    void deveCopiarOsDadosDoContatoParaAResposta() {
        var id = UUID.randomUUID();
        var criadoEm = Instant.parse("2026-12-01T15:00:00Z");
        var atualizadoEm = Instant.parse("2026-12-02T15:00:00Z");
        var contato = new Contato("Ana Teste", "+5511961234567", true, br.com.igrejabatistaimagem.consolidacao.enums.OrigemCadastroContato.FORMULARIO);
        ReflectionTestUtils.setField(contato, "id", id);
        ReflectionTestUtils.setField(contato, "criadoEm", criadoEm);
        ReflectionTestUtils.setField(contato, "atualizadoEm", atualizadoEm);

        var resposta = mapper.paraResposta(contato);

        assertThat(resposta).isEqualTo(new ContatoResponse(
                id, "Ana Teste", "+5511961234567", true, br.com.igrejabatistaimagem.consolidacao.enums.OrigemCadastroContato.FORMULARIO, criadoEm, atualizadoEm));
    }
}
