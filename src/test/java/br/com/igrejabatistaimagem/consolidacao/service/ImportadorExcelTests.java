package br.com.igrejabatistaimagem.consolidacao.service;

import static org.assertj.core.api.Assertions.*;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.time.LocalDateTime;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import br.com.igrejabatistaimagem.consolidacao.exception.ArquivoFormularioInvalidoException;

class ImportadorExcelTests {
    private static final String[] COLUNAS = {"Submission Date", "Qual Culto?", "Nome e Sobrenome",
            "Telefone (Whats)", "É Novo Convertido ou Renconciliação?", "Submission ID"};
    private final ImportadorExcel importador = new ImportadorExcel();

    @Test
    void deveLerSomenteOsSeisCamposPorCabecalhoSemDependerDaOrdem() throws Exception {
        try (var wb = new XSSFWorkbook()) {
            var sheet = wb.createSheet();
            String[] headers = {"Submission ID", "Idade", "Nome e Sobrenome", "Submission Date", "Bairro",
                    "Qual Culto?", "Gênero", "Telefone (Whats)", "É Novo Convertido ou Renconciliação?", "Autorização para contato"};
            var header = sheet.createRow(0);
            for (int i=0; i<headers.length; i++) header.createCell(i).setCellValue(headers[i]);
            String[] values = {"000123456789012345678901234567890", "25", "Ana Teste", "2026-10-10T12:00:00",
                    "Centro", "Culto Fé 19:30", "X", "(11) 96123-4567", "Reconciliação", "Sim"};
            var row = sheet.createRow(1);
            for (int i=0; i<values.length; i++) row.createCell(i).setCellValue(values[i]);
            var registro = importador.ler(arquivo(wb)).getFirst();
            assertThat(registro.identificador()).isEqualTo(values[0]);
            assertThat(registro.nome()).isEqualTo("Ana Teste");
            assertThat(registro.telefone()).isEqualTo("(11) 96123-4567");
            assertThat(registro.culto()).isEqualTo("Culto Fé 19:30");
            assertThat(registro.decisao()).isEqualTo("Reconciliação");
            assertThat(registro.linha()).isEqualTo(2);
            assertThat(registro.dadosOriginais()).hasSize(6).doesNotContainKeys("Idade", "Bairro", "Gênero", "Autorização para contato");
        }
    }

    @Test
    void identificadorNumericoDeveUsarDecimalDoXmlSemArredondamentoPorDouble() throws Exception {
        try (var wb = planilha()) {
            var row = wb.getSheetAt(0).createRow(1);
            row.createCell(2).setCellValue("Ana");
            var cell = row.createCell(5);
            cell.setCellValue(1);
            cell.getCTCell().setV("123456789012345678901234567890");
            assertThat(importador.ler(arquivo(wb)).getFirst().identificador()).isEqualTo("123456789012345678901234567890");
        }
    }

    @Test
    void devePreservarDataExcelENaoConverterNomeNumericoEmNomeDePessoa() throws Exception {
        try (var wb = planilha()) {
            var row = wb.getSheetAt(0).createRow(1);
            row.createCell(0).setCellValue(DateUtil.getExcelDate(LocalDateTime.of(2026, 10, 10, 12, 34, 56)));
            row.createCell(2).setCellValue(123);
            row.createCell(5).setCellValue("1");
            var registro = importador.ler(arquivo(wb)).getFirst();
            assertThat(LocalDateTime.parse(registro.dataOriginal())).isEqualTo(LocalDateTime.of(2026, 10, 10, 12, 34, 56));
            assertThat(registro.nome()).isNull();
        }
    }

    @Test
    void deveIgnorarColunasExtrasMesmoDuplicadasELinhasSemDadosSelecionados() throws Exception {
        try (var wb = planilha()) {
            var sheet = wb.getSheetAt(0);
            sheet.getRow(0).createCell(6).setCellValue("Coluna ignorada");
            sheet.getRow(0).createCell(7).setCellValue("Coluna ignorada");
            sheet.createRow(1).createCell(6).setCellValue("Somente dados ignorados");
            sheet.createRow(2);
            assertThat(importador.ler(arquivo(wb))).isEmpty();
        }
    }

    @Test
    void deveRecusarCabecalhoObrigatorioAusenteOuDuplicado() throws Exception {
        try (var wb = planilha()) {
            wb.getSheetAt(0).getRow(0).getCell(1).setCellValue("Não é a origem");
            assertThatThrownBy(() -> importador.ler(arquivo(wb))).isInstanceOf(ArquivoFormularioInvalidoException.class);
        }
        try (var wb = planilha()) {
            wb.getSheetAt(0).getRow(0).createCell(6).setCellValue("Nome e Sobrenome");
            assertThatThrownBy(() -> importador.ler(arquivo(wb))).isInstanceOf(ArquivoFormularioInvalidoException.class);
        }
    }

    @Test
    void deveRecusarArquivosInvalidosEExcessoDeLinhas() throws Exception {
        assertThatThrownBy(() -> importador.ler(new ByteArrayInputStream(new byte[]{1,2,3})))
                .isInstanceOf(ArquivoFormularioInvalidoException.class);
        try (var wb = planilha()) {
            for (int i=1; i<=10001; i++) wb.getSheetAt(0).createRow(i).createCell(5).setCellValue(Integer.toString(i));
            assertThatThrownBy(() -> importador.ler(arquivo(wb))).isInstanceOf(ArquivoFormularioInvalidoException.class)
                    .hasMessageContaining("10.000");
        }
    }

    private XSSFWorkbook planilha() {
        var wb = new XSSFWorkbook();
        var header = wb.createSheet().createRow(0);
        for (int i=0; i<COLUNAS.length; i++) header.createCell(i).setCellValue(COLUNAS[i]);
        return wb;
    }

    private ByteArrayInputStream arquivo(XSSFWorkbook wb) throws Exception {
        var out = new ByteArrayOutputStream();
        wb.write(out);
        return new ByteArrayInputStream(out.toByteArray());
    }
}
