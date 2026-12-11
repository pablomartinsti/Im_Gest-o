package br.com.igrejabatistaimagem.consolidacao.service;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.Normalizer;
import java.time.*;
import java.time.format.*;
import java.util.*;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import tools.jackson.databind.json.JsonMapper;

import br.com.igrejabatistaimagem.consolidacao.dto.request.*;
import br.com.igrejabatistaimagem.consolidacao.dto.response.*;
import br.com.igrejabatistaimagem.consolidacao.dto.response.ImportacaoFormularioResponse.ErroLinha;
import br.com.igrejabatistaimagem.consolidacao.entity.Formulario;
import br.com.igrejabatistaimagem.consolidacao.enums.*;
import br.com.igrejabatistaimagem.consolidacao.exception.*;
import br.com.igrejabatistaimagem.consolidacao.mapper.FormularioMapper;
import br.com.igrejabatistaimagem.consolidacao.repository.*;
import br.com.igrejabatistaimagem.consolidacao.service.ImportadorExcel.RegistroExcel;

@Service
@RequiredArgsConstructor
public class FormularioService {
    private static final ZoneId FUSO = ZoneId.of("America/Sao_Paulo");
    private final ImportadorExcel importadorExcel;
    private final NormalizadorTelefone normalizadorTelefone;
    private final FormularioRepository formularioRepository;
    private final ContatoRepository contatoRepository;
    private final AtendimentoRepository atendimentoRepository;
    private final OrigemFormularioService origemFormularioService;
    private final FormularioMapper formularioMapper;
    private final JsonMapper jsonMapper;

    @Transactional
    public FormularioResponse receber(FormularioRequest requisicao) {
        String telefone = normalizadorTelefone.normalizar(requisicao.telefone());
        var origem = origemFormularioService.buscarParaFormulario(requisicao.origemId());
        // Preserves the online form's existing consent contract.
        boolean autorizacao = true;
        Map<String, Object> dados = new LinkedHashMap<>();
        dados.put("Nome", requisicao.nome());
        dados.put("Telefone", requisicao.telefone());
        if (origem.getTipo() == TipoOrigemFormulario.CULTO) dados.put("Qual culto", origem.getNome());
        dados.put("Origem", origem.getNome());
        dados.put("Tipo de origem", origem.getTipo().name());
        dados.put("Conversão ou Reconciliação", requisicao.tipoDecisao().getDescricao());
        dados.put("Autorização para contato", "Sim");
        var formulario = new Formulario(jsonMapper.writeValueAsString(dados), origem.getId(),
                requisicao.tipoDecisao(), "FORMULARIO", autorizacao);
        vincularContato(formulario, requisicao.nome().strip(), telefone, autorizacao, OrigemCadastroContato.FORMULARIO, null);
        if (formulario.getContato() != null) formulario.getContato().alterarAutorizacaoContato(autorizacao);
        return formularioMapper.paraResposta(formularioRepository.save(formulario));
    }

    @Transactional
    public ImportacaoFormularioResponse importar(InputStream arquivo) {
        var registros = importadorExcel.ler(arquivo);
        Map<StatusTriagem, Integer> resultados = new EnumMap<>(StatusTriagem.class);
        List<ErroLinha> erros = new ArrayList<>();
        int importados = 0, duplicados = 0, pendentes = 0, rejeitados = 0;
        for (var registro : registros) {
            var origem = origemFormularioService.localizarCultoAtivo(registro.culto());
            if (origem.isEmpty()) {
                rejeitados++;
                erros.add(new ErroLinha(registro.linha(), "ORIGEM_INVALIDA",
                        "Informe uma origem CULTO ativa, existente e não ambígua. Regularize e importe novamente."));
                continue;
            }
            Instant data;
            try {
                data = lerDataOriginal(registro.dataOriginal());
            } catch (DateTimeException | IllegalArgumentException ex) {
                rejeitados++;
                erros.add(new ErroLinha(registro.linha(), "DATA_ORIGINAL_INVALIDA", "Informe uma data original válida."));
                continue;
            }
            String dados = jsonMapper.writeValueAsString(new TreeMap<>(registro.dadosOriginais()));
            String chave = StringUtils.hasText(registro.identificador())
                    ? "id:" + resumo(registro.identificador().strip()) : "linha:" + resumo(dados) + ":1";
            UUID id = UUID.randomUUID();
            TipoDecisao decisao = lerDecisao(registro.decisao());
            // None of the six allowed columns establishes consent. Imports never grant it.
            if (formularioRepository.inserirSeAusente(id, dados, chave, origem.get().getId(),
                    decisao == null ? null : decisao.name(), false, data) == 0) {
                duplicados++;
                continue;
            }
            var formulario = formularioRepository.findById(id).orElseThrow();
            if (!StringUtils.hasText(registro.nome()) || !StringUtils.hasText(registro.telefone())) {
                formulario.registrarTriagem(StatusTriagem.DADOS_INSUFICIENTES);
            } else if (!StringUtils.hasText(registro.decisao())) {
                formulario.registrarTriagem(StatusTriagem.DECISAO_AUSENTE);
            } else if (decisao == null) {
                formulario.registrarTriagem(StatusTriagem.DECISAO_INVALIDA);
            } else {
                consolidar(formulario, registro.nome(), registro.telefone(), OrigemCadastroContato.IMPORTACAO, null);
            }
            importados++;
            resultados.merge(formulario.getStatusTriagem(), 1, Integer::sum);
            if (formulario.getStatusTriagem() != StatusTriagem.VINCULADO) {
                pendentes++;
                erros.add(new ErroLinha(registro.linha(), formulario.getStatusTriagem().name(),
                        "Registro gravado com pendência de triagem; corrija e reprocesse o formulário."));
            }
        }
        return new ImportacaoFormularioResponse(registros.size(), importados, duplicados, pendentes, rejeitados,
                Map.copyOf(resultados), List.copyOf(erros));
    }

    @Transactional(readOnly = true)
    public Page<FormularioResponse> listar(StatusTriagem status, Pageable pagina) {
        var registros = status == null ? formularioRepository.findAll(pagina)
                : formularioRepository.findAllByStatusTriagem(status, pagina);
        return registros.map(formularioMapper::paraResposta);
    }

    @Transactional(readOnly = true)
    public FormularioResponse buscarPorId(UUID id) {
        return formularioRepository.findById(id).map(formularioMapper::paraResposta)
                .orElseThrow(FormularioNaoEncontradoException::new);
    }

    @Transactional
    public FormularioResponse corrigir(UUID id, CorrigirFormularioRequest requisicao, UUID responsavelId) {
        var origem = origemFormularioService.buscarParaFormulario(requisicao.origemId());
        var formulario = formularioRepository.buscarParaAtualizar(id).orElseThrow(FormularioNaoEncontradoException::new);
        if ("IMPORTACAO".equals(formulario.getOrigemRegistro()) && origem.getTipo() != TipoOrigemFormulario.CULTO) {
            throw new OrigemFormularioInvalidaException();
        }
        String anteriores = formulario.getDadosCorrigidos() == null
                ? formulario.getDadosOriginais() : formulario.getDadosCorrigidos();
        Map<String, Object> novos = new LinkedHashMap<>();
        boolean importado = "IMPORTACAO".equals(formulario.getOrigemRegistro());
        if (importado) {
            var dados = jsonMapper.readTree(anteriores);
            for (String campo : List.of("Submission Date", "Qual Culto?", "Nome e Sobrenome", "Telefone (Whats)",
                    "É Novo Convertido ou Renconciliação?", "Submission ID")) {
                if (dados.has(campo)) novos.put(campo, dados.get(campo));
            }
        }
        boolean autorizacao = requisicao.autorizacaoContato() == null
                ? formulario.isAutorizacaoContato() : requisicao.autorizacaoContato();
        novos.put(importado ? "Nome e Sobrenome" : "Nome", requisicao.nome().strip());
        novos.put(importado ? "Telefone (Whats)" : "Telefone", requisicao.telefone().strip());
        novos.put(importado ? "Qual Culto?" : "Origem", origem.getNome());
        novos.put(importado ? "É Novo Convertido ou Renconciliação?" : "Conversão ou Reconciliação",
                requisicao.tipoDecisao().getDescricao());
        novos.put("Autorização para contato", autorizacao ? "Sim" : "Não");
        String corrigidos = jsonMapper.writeValueAsString(novos);
        formularioRepository.registrarCorrecao(id, anteriores, corrigidos, Objects.requireNonNull(responsavelId));
        var contatoAtual = formulario.getContato();
        var atendimentoAtual = formulario.getAtendimento();
        boolean recorrente = formulario.isRecorrente();
        formulario.corrigir(corrigidos, origem.getId(), requisicao.tipoDecisao(), autorizacao);
        if (contatoAtual != null && atendimentoAtual != null) {
            contatoRepository.buscarPorIdParaAtualizar(contatoAtual.getId()).ifPresent(c -> {
                if (requisicao.autorizacaoContato() != null) c.alterarAutorizacaoContato(autorizacao);
            });
            formulario.vincular(contatoAtual, atendimentoAtual, recorrente);
        } else {
            consolidar(formulario, requisicao.nome(), requisicao.telefone(),
                    importado ? OrigemCadastroContato.IMPORTACAO : OrigemCadastroContato.FORMULARIO, recorrente ? Boolean.TRUE : null);
        }
        return formularioMapper.paraResposta(formulario);
    }

    @Transactional
    public FormularioResponse reprocessar(UUID id) {
        var formulario = formularioRepository.buscarParaAtualizar(id).orElseThrow(FormularioNaoEncontradoException::new);
        if (formulario.getStatusTriagem() == StatusTriagem.VINCULADO) return formularioMapper.paraResposta(formulario);
        origemFormularioService.buscarParaFormulario(formulario.getOrigemId());
        if (formulario.getTipoDecisao() == null) {
            formulario.registrarTriagem(StatusTriagem.DECISAO_AUSENTE);
            return formularioMapper.paraResposta(formulario);
        }
        var dados = jsonMapper.readTree(formulario.getDadosCorrigidos() == null
                ? formulario.getDadosOriginais() : formulario.getDadosCorrigidos());
        String nome = texto(dados, "Nome", "Nome e Sobrenome");
        String telefone = texto(dados, "Telefone", "Telefone (Whats)");
        consolidar(formulario, nome, telefone, "IMPORTACAO".equals(formulario.getOrigemRegistro())
                ? OrigemCadastroContato.IMPORTACAO : OrigemCadastroContato.FORMULARIO, formulario.isRecorrente() ? Boolean.TRUE : null);
        return formularioMapper.paraResposta(formulario);
    }

    private String texto(tools.jackson.databind.JsonNode dados, String... campos) {
        for (String campo : campos) if (dados.hasNonNull(campo)) return dados.get(campo).asText();
        return null;
    }

    private void consolidar(Formulario formulario, String nome, String telefone, OrigemCadastroContato origem,
            Boolean recorrente) {
        if (!StringUtils.hasText(nome) || !StringUtils.hasText(telefone)) {
            formulario.registrarTriagem(StatusTriagem.DADOS_INSUFICIENTES);
            return;
        }
        try {
            vincularContato(formulario, nome.strip(), normalizadorTelefone.normalizar(telefone),
                    formulario.isAutorizacaoContato(), origem, recorrente);
        } catch (TelefoneInvalidoException ex) {
            formulario.registrarTriagem(StatusTriagem.NUMERO_INCORRETO);
        }
    }

    private void vincularContato(Formulario formulario, String nome, String telefone,
            boolean autorizacao, OrigemCadastroContato origem, Boolean recorrente) {
        int inserido = contatoRepository.inserirSeTelefoneDisponivel(nome, telefone, autorizacao, origem.name());
        var contato = contatoRepository.buscarPorTelefoneParaAtualizar(telefone).orElseThrow();
        if (inserido == 0 && recorrente == null) formulario.marcarRecorrente();
        if (!contato.getNome().equalsIgnoreCase(nome)) {
            formulario.registrarTriagem(StatusTriagem.TELEFONE_EM_USO);
            return;
        }
        atendimentoRepository.abrirSeAusente(contato.getId());
        var atendimento = atendimentoRepository.buscarAtivoPorContato(contato.getId()).orElseThrow();
        formulario.vincular(contato, atendimento, recorrente == null ? inserido == 0 : recorrente);
    }

    private static TipoDecisao lerDecisao(String valor) {
        if (!StringUtils.hasText(valor)) return null;
        String texto = Normalizer.normalize(valor, Normalizer.Form.NFD).replaceAll("\\p{M}+", "")
                .strip().toLowerCase(Locale.ROOT);
        if (texto.contains("convers") || texto.contains("convert")) return TipoDecisao.CONVERSAO;
        if (texto.contains("reconcil")) return TipoDecisao.RECONCILIACAO;
        return null;
    }

    private static Instant lerDataOriginal(String valor) {
        if (!StringUtils.hasText(valor)) throw new IllegalArgumentException("Data ausente");
        String texto = valor.strip();
        try { return Instant.parse(texto); } catch (DateTimeParseException ignored) { }
        try { return OffsetDateTime.parse(texto).toInstant(); } catch (DateTimeParseException ignored) { }
        for (DateTimeFormatter formato : List.of(DateTimeFormatter.ISO_LOCAL_DATE_TIME,
                DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm[:ss]").withResolverStyle(ResolverStyle.STRICT),
                DateTimeFormatter.ofPattern("dd/MM/uuuu HH:mm[:ss]").withResolverStyle(ResolverStyle.STRICT),
                new DateTimeFormatterBuilder().parseCaseInsensitive().appendPattern("MMM d, uuuu h:mm a")
                        .toFormatter(Locale.ENGLISH))) {
            try { return LocalDateTime.parse(texto, formato).atZone(FUSO).toInstant(); }
            catch (DateTimeParseException ignored) { }
        }
        for (DateTimeFormatter formato : List.of(DateTimeFormatter.ISO_LOCAL_DATE,
                DateTimeFormatter.ofPattern("dd/MM/uuuu").withResolverStyle(ResolverStyle.STRICT))) {
            try { return LocalDate.parse(texto, formato).atStartOfDay(FUSO).toInstant(); }
            catch (DateTimeParseException ignored) { }
        }
        throw new IllegalArgumentException("Data inválida");
    }

    private static String resumo(String valor) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(valor.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 indisponível.", ex);
        }
    }
}
