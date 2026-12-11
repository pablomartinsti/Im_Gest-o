package br.com.igrejabatistaimagem.consolidacao.service;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.apache.poi.EncryptedDocumentException;
import org.apache.poi.ooxml.POIXMLException;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.util.RecordFormatException;
import org.apache.poi.xssf.usermodel.XSSFCell;
import org.apache.poi.xssf.usermodel.XSSFRow;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Component;

import br.com.igrejabatistaimagem.consolidacao.exception.ArquivoFormularioInvalidoException;

@Component
public class ImportadorExcel {
    private static final String INVALIDO = "Envie uma planilha Excel válida no formato .xlsx.";

    public List<RegistroExcel> ler(InputStream arquivo) {
        try (XSSFWorkbook planilha = new XSSFWorkbook(arquivo)) {
            if (planilha.isMacroEnabled() || planilha.getNumberOfSheets() == 0) {
                throw new ArquivoFormularioInvalidoException(INVALIDO);
            }
            var aba = planilha.getSheetAt(0);
            var formatador = new DataFormatter(Locale.forLanguageTag("pt-BR"));
            formatador.setUseCachedValuesForFormulaCells(true);
            Map<Campo, Integer> colunas = null;
            List<RegistroExcel> registros = new ArrayList<>();
            for (var row : aba) {
                var linha = (XSSFRow) row;
                if (colunas == null) {
                    if (java.util.stream.StreamSupport.stream(linha.spliterator(), false)
                            .allMatch(c -> formatador.formatCellValue(c).isBlank())) continue;
                    colunas = cabecalho(linha, formatador);
                    continue;
                }
                Map<Campo, String> valores = new EnumMap<>(Campo.class);
                Map<String, String> dados = new LinkedHashMap<>();
                for (Campo campo : Campo.values()) {
                    var cell = linha.getCell(colunas.get(campo));
                    String valor = lerCelula(cell, campo, formatador, planilha.isDate1904());
                    valores.put(campo, valor);
                    dados.put(campo.titulo, valor);
                }
                if (valores.values().stream().noneMatch(v -> v != null && !v.isBlank())) continue;
                if (registros.size() == 10000) {
                    throw new ArquivoFormularioInvalidoException("Limite de 10.000 linhas por importação.");
                }
                registros.add(new RegistroExcel(linha.getRowNum() + 1, valores.get(Campo.ID),
                        valores.get(Campo.NOME), valores.get(Campo.TELEFONE), valores.get(Campo.CULTO),
                        valores.get(Campo.DECISAO), valores.get(Campo.DATA), Collections.unmodifiableMap(dados)));
            }
            if (colunas == null) throw new ArquivoFormularioInvalidoException("A primeira aba precisa dos seis cabeçalhos do formulário.");
            return List.copyOf(registros);
        } catch (IOException | POIXMLException | IllegalArgumentException | EncryptedDocumentException | RecordFormatException ex) {
            throw new ArquivoFormularioInvalidoException(INVALIDO);
        }
    }

    private Map<Campo, Integer> cabecalho(XSSFRow linha, DataFormatter formatador) {
        Map<Campo, Integer> colunas = new EnumMap<>(Campo.class);
        for (var cell : linha) {
            String titulo = normalizar(formatador.formatCellValue(cell));
            Campo campo = switch (titulo) {
                case "submission date" -> Campo.DATA;
                case "qual culto" -> Campo.CULTO;
                case "nome e sobrenome" -> Campo.NOME;
                case "telefone whats" -> Campo.TELEFONE;
                case "e novo convertido ou renconciliacao", "e novo convertido ou reconciliacao" -> Campo.DECISAO;
                case "submission id" -> Campo.ID;
                default -> null;
            };
            // Unselected columns are neither read from data rows nor retained.
            if (campo != null && colunas.putIfAbsent(campo, cell.getColumnIndex()) != null) {
                throw new ArquivoFormularioInvalidoException("Cabeçalho obrigatório duplicado.");
            }
        }
        if (colunas.size() != Campo.values().length) {
            throw new ArquivoFormularioInvalidoException("Informe Submission Date, Qual Culto?, Nome e Sobrenome, Telefone (Whats), É Novo Convertido ou Renconciliação? e Submission ID.");
        }
        return colunas;
    }

    private String lerCelula(XSSFCell cell, Campo campo, DataFormatter formatador, boolean data1904) {
        if (cell == null) return null;
        CellType tipo = cell.getCellType() == CellType.FORMULA ? cell.getCachedFormulaResultType() : cell.getCellType();
        if (tipo == CellType.BLANK || cell.getCellType() == CellType.FORMULA && cell.getRawValue() == null) return null;
        if (tipo == CellType.STRING) return cell.getStringCellValue();
        if (campo == Campo.NOME) return null;
        if (tipo == CellType.NUMERIC && (campo == Campo.ID || campo == Campo.TELEFONE)) {
            // Read the XML decimal, never round-trip an external identifier through double.
            String raw = cell.getRawValue();
            return raw == null ? null : new BigDecimal(raw).stripTrailingZeros().toPlainString();
        }
        if (tipo == CellType.NUMERIC && campo == Campo.DATA && DateUtil.isValidExcelDate(cell.getNumericCellValue())) {
            return DateUtil.getLocalDateTime(cell.getNumericCellValue(), data1904).toString();
        }
        return formatador.formatCellValue(cell);
    }

    private static String normalizar(String titulo) {
        return Normalizer.normalize(titulo, Normalizer.Form.NFD).replaceAll("\\p{M}+", "")
                .toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ").strip();
    }

    private enum Campo {
        DATA("Submission Date"), CULTO("Qual Culto?"), NOME("Nome e Sobrenome"), TELEFONE("Telefone (Whats)"),
        DECISAO("É Novo Convertido ou Renconciliação?"), ID("Submission ID");
        final String titulo;
        Campo(String titulo) { this.titulo = titulo; }
    }

    public record RegistroExcel(int linha, String identificador, String nome, String telefone,
            String culto, String decisao, String dataOriginal, Map<String, String> dadosOriginais) {
    }
}
