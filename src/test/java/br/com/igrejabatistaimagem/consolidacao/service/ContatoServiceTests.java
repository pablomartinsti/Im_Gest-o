
package br.com.igrejabatistaimagem.consolidacao.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.json.JsonMapper;
import br.com.igrejabatistaimagem.consolidacao.dto.request.ContatoRequest;
import br.com.igrejabatistaimagem.consolidacao.entity.Contato;
import br.com.igrejabatistaimagem.consolidacao.enums.OrigemCadastroContato;
import br.com.igrejabatistaimagem.consolidacao.exception.*;
import br.com.igrejabatistaimagem.consolidacao.mapper.ContatoMapper;
import br.com.igrejabatistaimagem.consolidacao.repository.*;

@ExtendWith(MockitoExtension.class)
class ContatoServiceTests {
    private static final String TELEFONE = "+5511961234567";
    @Mock private ContatoRepository contatos;
    private ContatoService servico;

    @BeforeEach
    void prepararServico() {
        servico = new ContatoService(contatos, new NormalizadorTelefone(), new ContatoMapper(),
                mock(AtendimentoRepository.class), mock(AtendimentoService.class),
                mock(TentativaPrimeiroDisparoRepository.class), mock(JdbcClient.class), mock(JsonMapper.class));
    }

    @Test
    void deveBuscarPeloTelefoneNormalizado() {
        when(contatos.findByTelefone(TELEFONE)).thenReturn(Optional.of(contato()));
        assertThat(servico.buscarPorTelefone("(11) 96123-4567").telefone()).isEqualTo(TELEFONE);
    }

    @Test
    void deveInformarContatoInexistente() {
        UUID id = UUID.randomUUID();
        when(contatos.findById(id)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> servico.buscarPorId(id)).isInstanceOf(ContatoNaoEncontradoException.class);
    }

    @Test
    void devePesquisarPorNomeParcialETelefoneSemFormatacao() {
        var pagina = PageRequest.of(0, 10);

        when(contatos.findAll(
                org.mockito.ArgumentMatchers.<Specification<Contato>>any(),
                eq(pagina)))
                .thenReturn(Page.empty(pagina));

        servico.listar("  ANA  ", "(96123)", pagina);

        verify(contatos).findAll(
                org.mockito.ArgumentMatchers.<Specification<Contato>>any(),
                eq(pagina));

        assertThatThrownBy(() -> servico.listar(null, "abc", pagina))
                .isInstanceOf(TelefoneInvalidoException.class);
    }

    @Test
    void deveValidarAntesDeAlterarOPersistido() {
        UUID id = UUID.randomUUID();
        var atual = contato();
        when(contatos.buscarPorIdParaAtualizar(id)).thenReturn(Optional.of(atual));
        assertThatThrownBy(() -> servico.atualizar(id, new ContatoRequest("Outro", "123", null)))
                .isInstanceOf(TelefoneInvalidoException.class);
        assertThat(atual.getNome()).isEqualTo("Ana Teste");
        assertThat(atual.getTelefone()).isEqualTo(TELEFONE);
        verify(contatos, never()).saveAndFlush(any());
    }

    @Test
    void devePreservarAutorizacaoEBloqueioAoAtualizarTelefone() {
        UUID id = UUID.randomUUID();
        var atual = contato();
        Instant bloqueio = Instant.parse("2026-12-01T12:00:00Z");
        atual.bloquearPrimeiroDisparo(bloqueio);
        when(contatos.buscarPorIdParaAtualizar(id)).thenReturn(Optional.of(atual));
        when(contatos.saveAndFlush(atual)).thenReturn(atual);
        var resposta = servico.atualizar(id, new ContatoRequest("  Ana Atualizada  ", "(11) 96234-5678", null));
        assertThat(resposta.nome()).isEqualTo("Ana Atualizada");
        assertThat(resposta.telefone()).isEqualTo("+5511962345678");
        assertThat(resposta.autorizacaoContato()).isTrue();
        assertThat(atual.getPrimeiroDisparoReservadoEm()).isEqualTo(bloqueio);
    }

    @Test
    void deveTraduzirConflitoDeTelefoneSemOcultarOutrasRestricoes() {
        UUID id = UUID.randomUUID();
        var atual = contato();
        when(contatos.buscarPorIdParaAtualizar(id)).thenReturn(Optional.of(atual));
        var violacao = mock(ConstraintViolationException.class);
        when(violacao.getConstraintName()).thenReturn("uq_contatos_telefone", "outra_restricao");
        var erro = new DataIntegrityViolationException("Duplicidade", violacao);
        when(contatos.saveAndFlush(atual)).thenThrow(erro);
        var dados = new ContatoRequest("Ana Teste", TELEFONE, null);
        assertThatThrownBy(() -> servico.atualizar(id, dados)).isInstanceOf(TelefoneEmUsoException.class);
        assertThatThrownBy(() -> servico.atualizar(id, dados)).isSameAs(erro);
    }

    private Contato contato() {
        return new Contato("Ana Teste", TELEFONE, true, OrigemCadastroContato.FORMULARIO);
    }
}
