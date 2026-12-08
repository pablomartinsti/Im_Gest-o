package br.com.igrejabatistaimagem.consolidacao.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;

import org.apache.poi.xssf.usermodel.XSSFCell;
import org.apache.poi.xssf.usermodel.XSSFRow;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import br.com.igrejabatistaimagem.consolidacao.exception.ArquivoFormularioInvalidoException;

class ImportadorExcelTests {

    private final ImportadorExcel importador = new ImportadorExcel();

    @Test
    void deveLerPrimeiraAbaEPreservarTitulosEDadosOriginais() throws IOException {
        var arquivo = planilha(livro -> {
            var aba = livro.createSheet("Respostas");
            aba.createRow(0).createCell(0).setCellValue("   ");
            cabecalho(aba.createRow(2), "ID da resposta", "Qual é o seu nome completo?", "WhatsApp com DDD",
                    "Idade", "Bairro", "Você está se reconciliando?");

            var linha = aba.createRow(3);
            linha.createCell(0).setCellValue(24);
            linha.createCell(1).setCellValue("  Ana da Silva  ");
            XSSFCell telefone = linha.createCell(2);
            telefone.setCellValue(5511987654321d);
            var estilo = livro.createCellStyle();
            estilo.setDataFormat(livro.createDataFormat().getFormat("0.00E+00"));
            telefone.setCellStyle(estilo);
            linha.createCell(3).setCellValue(24);
            linha.createCell(4).setCellValue("Jardim América");
            linha.createCell(5).setCellValue("Sim");

            livro.createSheet("Outra aba").createRow(0).createCell(0).setCellValue("Informações auxiliares");
        });

        assertThat(importador.ler(arquivo)).singleElement().satisfies(registro -> {
            assertThat(registro.identificador()).isEqualTo("24");
            assertThat(registro.nome()).isEqualTo("  Ana da Silva  ");
            assertThat(registro.telefone()).isEqualTo("5511987654321");
            assertThat(registro.idade()).isEqualTo("24");
            assertThat(registro.bairro()).isEqualTo("Jardim América");
            assertThat(registro.dadosOriginais()).hasSize(6)
                    .containsEntry("Qual é o seu nome completo?", "  Ana da Silva  ")
                    .containsEntry("WhatsApp com DDD", "5511987654321")
                    .containsEntry("Você está se reconciliando?", "Sim");
        });
    }

    @Test
    void deveManterRespostasIncompletasEIgnorarLinhasVazias() throws IOException {
        var arquivo = planilha(livro -> {
            var aba = livro.createSheet();
            cabecalho(aba.createRow(0), "Nome", "Celular", "Idade");
            aba.createRow(1).createCell(0).setCellValue("Ana");
            aba.createRow(2).createCell(0).setCellValue("   ");
            aba.createRow(3).createCell(2).setCellValue("20 anos");
        });

        var registros = importador.ler(arquivo);

        assertThat(registros).hasSize(2);
        assertThat(registros.get(0).nome()).isEqualTo("Ana");
        assertThat(registros.get(0).telefone()).isNull();
        assertThat(registros.get(0).dadosOriginais()).containsEntry("Celular", null);
        assertThat(registros.get(1).nome()).isNull();
        assertThat(registros.get(1).idade()).isEqualTo("20 anos");
    }

    @Test
    void deveUsarApenasResultadosDeFormulasGravadosNaPlanilha() throws IOException {
        var arquivo = planilha(livro -> {
            var aba = livro.createSheet();
            var outraAba = livro.createSheet("Dados");
            outraAba.createRow(0).createCell(0).setCellValue("Valor referenciado pela fórmula");
            cabecalho(aba.createRow(0), "Nome", "Telefone", "Bairro");
            var linha = aba.createRow(1);

            var nome = linha.createCell(0);
            nome.setCellFormula("Dados!A1");
            nome.setCellValue("Ana");

            var telefone = linha.createCell(1);
            telefone.setCellFormula("5511000000000");
            telefone.setCellValue(5511987654321d);

            linha.createCell(2).setCellFormula("Dados!A1");
        });

        assertThat(importador.ler(arquivo)).singleElement().satisfies(registro -> {
            assertThat(registro.nome()).isEqualTo("Ana");
            assertThat(registro.telefone()).isEqualTo("5511987654321");
            assertThat(registro.bairro()).isNull();
        });
    }

    @Test
    void deveRejeitarPlanilhaSemColunaDeTelefone() throws IOException {
        var arquivo = planilha(livro -> cabecalho(livro.createSheet().createRow(0), "Nome", "Bairro"));

        assertThatThrownBy(() -> importador.ler(arquivo))
                .isInstanceOf(ArquivoFormularioInvalidoException.class)
                .hasMessageContaining("Nome e Telefone");
    }

    @Test
    void deveRejeitarAliasAmbiguoParaMesmaColuna() throws IOException {
        var arquivo = planilha(livro -> cabecalho(livro.createSheet().createRow(0), "Nome", "Telefone", "WhatsApp"));

        assertThatThrownBy(() -> importador.ler(arquivo))
                .isInstanceOf(ArquivoFormularioInvalidoException.class)
                .hasMessageContaining("ambíguos");
    }

    @Test
    void deveRejeitarDadosSemTituloParaEvitarDescarteDeRespostas() throws IOException {
        var arquivo = planilha(livro -> {
            var aba = livro.createSheet();
            cabecalho(aba.createRow(0), "Nome", "Telefone");
            aba.createRow(1).createCell(2).setCellValue("Dado sem coluna correspondente");
        });

        assertThatThrownBy(() -> importador.ler(arquivo))
                .isInstanceOf(ArquivoFormularioInvalidoException.class)
                .hasMessageContaining("coluna sem título");
    }

    @Test
    void deveRejeitarFormatoInvalidoComMensagemSegura() {
        var arquivo = new ByteArrayInputStream("Texto privado, sem formato de planilha".getBytes(StandardCharsets.UTF_8));

        assertThatThrownBy(() -> importador.ler(arquivo))
                .isInstanceOf(ArquivoFormularioInvalidoException.class)
                .hasMessage("Envie uma planilha Excel válida no formato .xlsx.");
    }

    private void cabecalho(XSSFRow linha, String... titulos) {
        for (int indice = 0; indice < titulos.length; indice++) {
            linha.createCell(indice).setCellValue(titulos[indice]);
        }
    }

    private ByteArrayInputStream planilha(Consumer<XSSFWorkbook> preencher) throws IOException {
        try (XSSFWorkbook livro = new XSSFWorkbook(); ByteArrayOutputStream conteudo = new ByteArrayOutputStream()) {
            preencher.accept(livro);
            livro.write(conteudo);
            return new ByteArrayInputStream(conteudo.toByteArray());
        }
    }
}
