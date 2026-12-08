package br.com.igrejabatistaimagem.consolidacao.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import jakarta.persistence.EntityManager;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.annotation.Transactional;

import br.com.igrejabatistaimagem.config.PostgreSqlTesteConfig;
import br.com.igrejabatistaimagem.consolidacao.entity.Contato;
import br.com.igrejabatistaimagem.consolidacao.enums.OrigemCadastroContato;

@SpringBootTest(properties={"seguranca.admin.email=admin.fixture@example.test", "seguranca.admin.senha=Senha-Fixture-123!", "integracoes.whatsapp.phone-number-id="})
@AutoConfigureMockMvc(addFilters = false)
@Import(PostgreSqlTesteConfig.class)
@Transactional
class ContatoRepositoryTests {

    @Autowired
    private ContatoRepository contatos;

    @Autowired
    private EntityManager entityManager;

    @Test
    void devePersistirERecuperarContatoPeloTelefone() {
        var telefone = "+5521981235674";
        var salvo = contatos.saveAndFlush(new Contato("Contato de teste", telefone, null, null));
        entityManager.clear();

        var encontrado = contatos.findByTelefone(telefone).orElseThrow();

        assertThat(encontrado.getId()).isEqualTo(salvo.getId());
        assertThat(encontrado.getNome()).isEqualTo("Contato de teste");
        assertThat(encontrado.getTelefone()).isEqualTo(telefone);
        assertThat(encontrado.getCriadoEm()).isNotNull();
        assertThat(encontrado.getAtualizadoEm()).isNotNull();
    }

    @Test
    void deveRejeitarDoisContatosComOMesmoNumeroNoBanco() {
        var telefone = "+5521981235675";
        contatos.saveAndFlush(new Contato("Primeiro contato", telefone, null, null));
        var segundoContato = new Contato("Segundo contato", telefone, null, null);

        assertThatThrownBy(() -> contatos.saveAndFlush(segundoContato))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void deveManterOContatoOriginalQuandoAInsercaoEncontrarTelefoneEmUso() {
        var telefone = "+5521981235676";
        var insercaoOriginal = contatos.inserirSeTelefoneDisponivel(
                "Primeiro contato", telefone, null, null, false, "MANUAL");
        var insercaoRepetida = contatos.inserirSeTelefoneDisponivel(
                "Segundo contato", telefone, (short) 30, "Centro", true, "FORMULARIO");

        var encontrado = contatos.findByTelefone(telefone).orElseThrow();

        assertThat(insercaoOriginal).isEqualTo(1);
        assertThat(insercaoRepetida).isZero();
        assertThat(encontrado.getNome()).isEqualTo("Primeiro contato");
        assertThat(encontrado.getIdade()).isNull();
        assertThat(encontrado.getBairro()).isNull();
        assertThat(encontrado.isAutorizacaoContato()).isFalse();
        assertThat(encontrado.getOrigemCadastro()).isEqualTo(OrigemCadastroContato.MANUAL);
    }
}
