package br.com.igrejabatistaimagem.consolidacao.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;

import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import br.com.igrejabatistaimagem.consolidacao.dto.request.ContatoRequest;
import br.com.igrejabatistaimagem.consolidacao.entity.Contato;
import br.com.igrejabatistaimagem.consolidacao.exception.ContatoNaoEncontradoException;
import br.com.igrejabatistaimagem.consolidacao.exception.TelefoneEmUsoException;
import br.com.igrejabatistaimagem.consolidacao.exception.TelefoneInvalidoException;
import br.com.igrejabatistaimagem.consolidacao.mapper.ContatoMapper;
import br.com.igrejabatistaimagem.consolidacao.repository.ContatoRepository;
import br.com.igrejabatistaimagem.consolidacao.repository.AtendimentoRepository;
import br.com.igrejabatistaimagem.consolidacao.repository.TentativaPrimeiroDisparoRepository;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith(MockitoExtension.class)
class ContatoServiceTests {

    private static final String TELEFONE_NORMALIZADO = "+5511961234567";

    @Mock
    private ContatoRepository contatos;

    @Mock
    private AtendimentoRepository atendimentos;

    @Mock
    private TentativaPrimeiroDisparoRepository tentativas;

    private ContatoService servico;

    @BeforeEach
    void prepararServico() {
        servico = new ContatoService(contatos, new NormalizadorTelefone(), new ContatoMapper(),
                atendimentos, mock(AtendimentoService.class), tentativas,
                mock(JdbcClient.class), mock(JsonMapper.class));
    }

    @Test
    void deveNormalizarTelefoneELimparDadosAoCadastrar() {
        when(contatos.saveAndFlush(any(Contato.class))).thenAnswer(chamada -> chamada.getArgument(0));

        var resposta = servico.cadastrar(new ContatoRequest("  Ana Teste  ", "(11) 96123-4567", (short) 25, "  "));

        var contatoSalvo = ArgumentCaptor.forClass(Contato.class);
        verify(contatos).saveAndFlush(contatoSalvo.capture());
        assertThat(contatoSalvo.getValue().getTelefone()).isEqualTo(TELEFONE_NORMALIZADO);
        assertThat(resposta.nome()).isEqualTo("Ana Teste");
        assertThat(resposta.telefone()).isEqualTo(TELEFONE_NORMALIZADO);
        assertThat(resposta.idade()).isEqualTo((short) 25);
        assertThat(resposta.bairro()).isNull();
    }

    @Test
    void deveBuscarPeloTelefoneNormalizado() {
        when(contatos.findByTelefone(TELEFONE_NORMALIZADO))
                .thenReturn(Optional.of(new Contato("Ana Teste", TELEFONE_NORMALIZADO, null, null)));

        var resposta = servico.buscarPorTelefone("+55 11 96123-4567");

        assertThat(resposta.nome()).isEqualTo("Ana Teste");
        assertThat(resposta.telefone()).isEqualTo(TELEFONE_NORMALIZADO);
    }

    @Test
    void deveInformarContatoInexistenteAoConsultarPorId() {
        var id = UUID.randomUUID();
        when(contatos.findById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> servico.buscarPorId(id)).isInstanceOf(ContatoNaoEncontradoException.class);
    }

    @Test
    void devePreservarOsDadosAoReceberTelefoneInvalidoNaAtualizacao() {
        var id = UUID.randomUUID();
        var contatoExistente = new Contato("Ana Teste", TELEFONE_NORMALIZADO, (short) 25, "Centro");
        when(contatos.findById(id)).thenReturn(Optional.of(contatoExistente));

        var dados = new ContatoRequest("Novo nome", "123", null, null);

        assertThatThrownBy(() -> servico.atualizar(id, dados)).isInstanceOf(TelefoneInvalidoException.class);
        verify(contatos, never()).saveAndFlush(any(Contato.class));
        assertThat(contatoExistente.getNome()).isEqualTo("Ana Teste");
        assertThat(contatoExistente.getTelefone()).isEqualTo(TELEFONE_NORMALIZADO);
        assertThat(contatoExistente.getIdade()).isEqualTo((short) 25);
        assertThat(contatoExistente.getBairro()).isEqualTo("Centro");
    }

    @Test
    void deveTraduzirARestricaoDeTelefoneUnico() {
        var violacao = mock(ConstraintViolationException.class);
        when(violacao.getConstraintName()).thenReturn("uq_contatos_telefone");
        when(contatos.saveAndFlush(any(Contato.class)))
                .thenThrow(new DataIntegrityViolationException("Telefone duplicado", violacao));

        var dados = new ContatoRequest("Ana Teste", TELEFONE_NORMALIZADO, null, null);

        assertThatThrownBy(() -> servico.cadastrar(dados)).isInstanceOf(TelefoneEmUsoException.class);
    }

    @Test
    void devePropagarFalhaDeIntegridadeDeOutraRestricao() {
        var violacao = mock(ConstraintViolationException.class);
        when(violacao.getConstraintName()).thenReturn("ck_contatos_idade");
        var erro = new DataIntegrityViolationException("Violação de integridade", violacao);
        when(contatos.saveAndFlush(any(Contato.class))).thenThrow(erro);

        var dados = new ContatoRequest("Ana Teste", TELEFONE_NORMALIZADO, null, null);

        assertThatThrownBy(() -> servico.cadastrar(dados)).isSameAs(erro);
    }
}
