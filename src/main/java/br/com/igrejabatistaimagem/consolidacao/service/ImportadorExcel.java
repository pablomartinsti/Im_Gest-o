package br.com.igrejabatistaimagem.consolidacao.service;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.apache.poi.EncryptedDocumentException;
import org.apache.poi.ooxml.POIXMLException;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.util.RecordFormatException;
import org.apache.poi.xssf.usermodel.XSSFCell;
import org.apache.poi.xssf.usermodel.XSSFRow;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Component;

import br.com.igrejabatistaimagem.consolidacao.exception.ArquivoFormularioInvalidoException;

@Component
public class ImportadorExcel {

    private static final String FORMATO_INVALIDO = "Envie uma planilha Excel válida no formato .xlsx.";
    private static final String CABECALHO_INCOMPLETO = "A primeira aba deve ter as colunas Nome e Telefone.";

    public List<RegistroExcel> ler(InputStream arquivo) {
        try (XSSFWorkbook planilha = new XSSFWorkbook(arquivo)) {
            if (planilha.isMacroEnabled()) {
                throw new ArquivoFormularioInvalidoException(FORMATO_INVALIDO);
            }
            if (planilha.getNumberOfSheets() == 0) {
                throw new ArquivoFormularioInvalidoException(CABECALHO_INCOMPLETO);
            }
            return lerRespostas(planilha.getSheetAt(0));
        } catch (IOException | POIXMLException | IllegalArgumentException | EncryptedDocumentException
                | RecordFormatException ex) {
            throw new ArquivoFormularioInvalidoException(FORMATO_INVALIDO);
        }
    }

    private List<RegistroExcel> lerRespostas(XSSFSheet aba) {
        DataFormatter formatador = new DataFormatter(Locale.forLanguageTag("pt-BR"));
        formatador.setUseCachedValuesForFormulaCells(true);
        Map<Integer, Coluna> colunas = Map.of();
        List<RegistroExcel> registros = new ArrayList<>();
        for (var linha : aba) {
            if (colunas.isEmpty()) {
                colunas = lerCabecalho((XSSFRow) linha, formatador);
                continue;
            }
            RegistroExcel registro = lerRegistro((XSSFRow) linha, colunas, formatador);
            if (registro != null) {
                registros.add(registro);
            }
        }
        if (colunas.isEmpty()) {
            throw new ArquivoFormularioInvalidoException(CABECALHO_INCOMPLETO);
        }
        return List.copyOf(registros);
    }

    private Map<Integer, Coluna> lerCabecalho(XSSFRow linha, DataFormatter formatador) {
        Map<Integer, Coluna> colunas = new LinkedHashMap<>();
        Set<String> titulosEncontrados = new HashSet<>();
        Set<Campo> camposEncontrados = new HashSet<>();
        for (Cell celula : linha) {
            String titulo = lerCelula((XSSFCell) celula, null, formatador);
            if (!temConteudo(titulo)) {
                continue;
            }
            String tituloNormalizado = normalizarTitulo(titulo);
            Campo campo = identificarCampo(tituloNormalizado);
            if (!titulosEncontrados.add(tituloNormalizado) || (campo != null && !camposEncontrados.add(campo))) {
                throw new ArquivoFormularioInvalidoException("A primeira aba tem títulos de coluna duplicados ou ambíguos.");
            }
            colunas.put(celula.getColumnIndex(), new Coluna(titulo, campo));
        }
        if (!colunas.isEmpty() && (!camposEncontrados.contains(Campo.NOME) || !camposEncontrados.contains(Campo.TELEFONE))) {
            throw new ArquivoFormularioInvalidoException(CABECALHO_INCOMPLETO);
        }
        return colunas;
    }

    private RegistroExcel lerRegistro(XSSFRow linha, Map<Integer, Coluna> colunas, DataFormatter formatador) {
        Map<String, String> originais = new LinkedHashMap<>();
        Map<Campo, String> campos = new EnumMap<>(Campo.class);
        boolean temDados = false;
        for (var entrada : colunas.entrySet()) {
            Coluna coluna = entrada.getValue();
            XSSFCell celula = linha.getCell(entrada.getKey());
            String valor = lerCelula(celula, coluna.campo(), formatador);
            originais.put(coluna.titulo(), valor);
            if (coluna.campo() != null && (coluna.campo() != Campo.NOME || tipoDoValor(celula) == CellType.STRING)) {
                campos.put(coluna.campo(), coluna.campo() == Campo.DECISAO
                        ? interpretarDecisao(coluna.titulo(), valor)
                        : valor);
            }
            temDados |= temConteudo(valor);
        }
        for (Cell celula : linha) {
            if (!colunas.containsKey(celula.getColumnIndex()) && temConteudo(lerCelula((XSSFCell) celula, null, formatador))) {
                throw new ArquivoFormularioInvalidoException("A primeira aba tem dados em uma coluna sem título.");
            }
        }
        if (!temDados) {
            return null;
        }
        return new RegistroExcel(campos.get(Campo.IDENTIFICADOR), campos.get(Campo.NOME), campos.get(Campo.TELEFONE),
                campos.get(Campo.IDADE), campos.get(Campo.BAIRRO), campos.get(Campo.ORIGEM),
                campos.get(Campo.TIPO_ORIGEM), campos.get(Campo.CULTO), campos.get(Campo.DECISAO),
                autorizacaoExplicita(campos.get(Campo.AUTORIZACAO)), Collections.unmodifiableMap(originais));
    }

    private String lerCelula(XSSFCell celula, Campo campo, DataFormatter formatador) {
        CellType tipo = tipoDoValor(celula);
        if (tipo == CellType.BLANK) {
            return null;
        }
        if (tipo == CellType.STRING) {
            return celula.getStringCellValue();
        }
        if (tipo == CellType.NUMERIC && (campo == Campo.TELEFONE || campo == Campo.IDENTIFICADOR)) {
            String numero = BigDecimal.valueOf(celula.getNumericCellValue()).stripTrailingZeros().toPlainString();
            return campo == Campo.TELEFONE ? numero.replace('.', ',') : numero;
        }
        return formatador.formatCellValue(celula);
    }

    private CellType tipoDoValor(XSSFCell celula) {
        if (celula == null) {
            return CellType.BLANK;
        }
        if (celula.getCellType() == CellType.FORMULA) {
            String valorGravado = celula.getRawValue();
            return valorGravado == null || valorGravado.isEmpty() ? CellType.BLANK : celula.getCachedFormulaResultType();
        }
        return celula.getCellType();
    }

    private boolean temConteudo(String valor) {
        return valor != null && !valor.isBlank();
    }

    private boolean autorizacaoExplicita(String valor) {
        if (valor == null) return false;
        String normalizado = normalizarTitulo(valor);
        return Set.of("sim", "yes", "true", "concordo", "autorizo").contains(normalizado)
                || normalizado.startsWith("sim ") || normalizado.startsWith("yes ");
    }

    private String interpretarDecisao(String titulo, String valor) {
        if (!temConteudo(valor)) return valor;
        String resposta = normalizarTitulo(valor);
        String pergunta = normalizarTitulo(titulo);
        if (Set.of("sim", "yes", "true").contains(resposta)) {
            if (pergunta.contains("reconcil")) return "RECONCILIACAO";
            if (pergunta.contains("convers")) return "CONVERSAO";
        }
        return valor;
    }

    private String normalizarTitulo(String titulo) {
        return Normalizer.normalize(titulo, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", " ")
                .strip();
    }

    private Campo identificarCampo(String titulo) {
        if (titulo.contains("decis") || titulo.contains("convers") || titulo.contains("reconcil")) {
            return Campo.DECISAO;
        }
        return switch (titulo) {
            case "id", "id da resposta", "identificador da resposta", "response id", "submission id" -> Campo.IDENTIFICADOR;
            case "nome", "nome e sobrenome", "nome completo", "nome da pessoa", "nome completo da pessoa", "name", "full name",
                    "qual seu nome", "qual o seu nome", "qual e o seu nome", "qual seu nome completo",
                    "qual o seu nome completo", "qual e o seu nome completo" -> Campo.NOME;
            case "telefone", "telefone com ddd", "numero de telefone", "celular", "celular com ddd", "numero de celular",
                    "whatsapp", "whatsapp com ddd", "numero do whatsapp", "numero de whatsapp", "phone", "phone number",
                    "telefone whatsapp", "qual seu telefone", "qual o seu telefone", "qual e o seu telefone",
                    "qual o seu numero de telefone", "qual e o seu numero de telefone", "qual o seu celular",
                    "qual e o seu celular", "qual o seu whatsapp", "qual e o seu whatsapp", "qual o seu numero de whatsapp",
                    "qual e o seu numero de whatsapp", "qual o seu numero do whatsapp", "qual e o seu numero do whatsapp" -> Campo.TELEFONE;
            case "idade", "qual a sua idade", "qual e a sua idade", "qual a idade do visitante" -> Campo.IDADE;
            case "bairro", "bairro onde mora", "qual o seu bairro", "qual e o seu bairro",
                    "qual o bairro do visitante" -> Campo.BAIRRO;
            case "origem" -> Campo.ORIGEM;
            case "tipo de origem" -> Campo.TIPO_ORIGEM;
            case "qual culto" -> Campo.CULTO;
            case "conversao ou reconciliacao", "tipo de decisao", "decisao" -> Campo.DECISAO;
            case "autorizacao para contato", "autorizo contato", "consentimento para contato" -> Campo.AUTORIZACAO;
            default -> null;
        };
    }

    private enum Campo {
        IDENTIFICADOR, NOME, TELEFONE, IDADE, BAIRRO, ORIGEM, TIPO_ORIGEM, CULTO, DECISAO, AUTORIZACAO
    }

    private record Coluna(String titulo, Campo campo) {
    }

    public record RegistroExcel(String identificador, String nome, String telefone, String idade, String bairro,
            String origem, String tipoOrigem, String culto, String decisao, boolean autorizacaoContato,
            Map<String, String> dadosOriginais) {
    }
}
