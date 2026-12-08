package br.com.igrejabatistaimagem.consolidacao.service;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;

import lombok.RequiredArgsConstructor;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import tools.jackson.databind.json.JsonMapper;

import br.com.igrejabatistaimagem.consolidacao.dto.request.FormularioRequest;
import br.com.igrejabatistaimagem.consolidacao.dto.request.CorrigirFormularioRequest;
import br.com.igrejabatistaimagem.consolidacao.dto.response.FormularioResponse;
import br.com.igrejabatistaimagem.consolidacao.dto.response.ImportacaoFormularioResponse;
import br.com.igrejabatistaimagem.consolidacao.dto.response.OrigemFormularioResponse;
import br.com.igrejabatistaimagem.consolidacao.entity.Formulario;
import br.com.igrejabatistaimagem.consolidacao.entity.OrigemFormulario;
import br.com.igrejabatistaimagem.consolidacao.enums.StatusTriagem;
import br.com.igrejabatistaimagem.consolidacao.enums.OrigemCadastroContato;
import br.com.igrejabatistaimagem.consolidacao.enums.TipoDecisao;
import br.com.igrejabatistaimagem.consolidacao.enums.TipoOrigemFormulario;
import br.com.igrejabatistaimagem.consolidacao.exception.FormularioNaoEncontradoException;
import br.com.igrejabatistaimagem.consolidacao.exception.OrigemFormularioInvalidaException;
import br.com.igrejabatistaimagem.consolidacao.exception.TelefoneInvalidoException;
import br.com.igrejabatistaimagem.consolidacao.mapper.FormularioMapper;
import br.com.igrejabatistaimagem.consolidacao.repository.AtendimentoRepository;
import br.com.igrejabatistaimagem.consolidacao.repository.ContatoRepository;
import br.com.igrejabatistaimagem.consolidacao.repository.FormularioRepository;
import br.com.igrejabatistaimagem.consolidacao.service.ImportadorExcel.RegistroExcel;

@Service
@RequiredArgsConstructor
public class FormularioService {

    private final ImportadorExcel importadorExcel;
    private final NormalizadorTelefone normalizadorTelefone;
    private final FormularioRepository formularioRepository;
    private final ContatoRepository contatoRepository;
    private final AtendimentoRepository atendimentoRepository;
    private final OrigemFormularioService origemFormularioService;
    private final FormularioMapper formularioMapper;
    private final JsonMapper jsonMapper;
    private final JdbcClient jdbc;

    @Transactional
    public FormularioResponse receber(FormularioRequest requisicao) {
        String telefone = normalizadorTelefone.normalizar(requisicao.telefone());
        var origem = origemFormularioService.buscarParaFormulario(requisicao.origemId());
        var decisao = requisicao.tipoDecisao();

        Map<String, String> dadosOriginais = new LinkedHashMap<>();
        boolean autorizacaoContato = true;
        if (origem == null || origem.getTipo() == TipoOrigemFormulario.CULTO) {
            dadosOriginais.put("Qual culto", origem == null ? null : origem.getNome());
        }
        if (origem != null) {
            dadosOriginais.put("Origem", origem.getNome());
            dadosOriginais.put("Tipo de origem", origem.getTipo().name());
        }
        dadosOriginais.put("Nome", requisicao.nome());
        dadosOriginais.put("Telefone", requisicao.telefone());
        dadosOriginais.put("Conversão ou Reconciliação", decisao.getDescricao());
        dadosOriginais.put("Autorização para contato", "Sim");

        var formulario = new Formulario(jsonMapper.writeValueAsString(dadosOriginais), requisicao.origemId(),
                decisao, "FORMULARIO", autorizacaoContato);
        vincularContato(formulario, requisicao.nome().strip(), telefone, null, null, autorizacaoContato,
                OrigemCadastroContato.FORMULARIO, null);
        if (formulario.getContato() != null) {
            formulario.getContato().alterarAutorizacaoContato(autorizacaoContato);
        }
        return formularioMapper.paraResposta(formularioRepository.save(formulario));
    }

    @Transactional
    public ImportacaoFormularioResponse importar(InputStream arquivo, UUID origemPadrao) {
        var registros = importadorExcel.ler(arquivo);
        if (registros.size() > 10000) throw new br.com.igrejabatistaimagem.consolidacao.exception.ArquivoFormularioInvalidoException("Limite de 10.000 linhas por importação.");
        // Resolve todas as origens antes de persistir qualquer linha.
        var padrao = origemPadrao == null ? null : origemFormularioService.buscarParaFormulario(origemPadrao);
        var disponiveis = origemFormularioService.listar(null);
        var origens = registros.stream().map(registro -> resolverOrigem(registro, padrao, disponiveis)).toList();
        origens.stream().distinct().sorted().forEach(origemFormularioService::buscarParaFormulario);
        Map<String, Integer> ocorrencias = new HashMap<>();
        Map<StatusTriagem, Integer> resultados = new EnumMap<>(StatusTriagem.class);
        int importados = 0;

        for (int indice = 0; indice < registros.size(); indice++) {
            var registro = registros.get(indice);
            UUID origemId = origens.get(indice);
            String dados = jsonMapper.writeValueAsString(new TreeMap<>(registro.dadosOriginais()));
            String chave = chaveImportacao(registro, dados, ocorrencias);
            var resultado = registrar(registro, dados, chave, origemId);
            if (resultado.isPresent()) {
                importados++;
                resultados.merge(resultado.get(), 1, Integer::sum);
            }
        }

        return new ImportacaoFormularioResponse(
                registros.size(), importados, registros.size() - importados, Map.copyOf(resultados));
    }

    @Transactional(readOnly = true)
    public Page<FormularioResponse> listar(StatusTriagem status, Pageable pagina) {
        var formularios = status == null
                ? formularioRepository.findAll(pagina)
                : formularioRepository.findAllByStatusTriagem(status, pagina);
        return formularios.map(formularioMapper::paraResposta);
    }

    @Transactional(readOnly = true)
    public FormularioResponse buscarPorId(UUID id) {
        return formularioRepository.findById(id)
                .map(formularioMapper::paraResposta)
                .orElseThrow(FormularioNaoEncontradoException::new);
    }

    private Optional<StatusTriagem> registrar(RegistroExcel registro, String dados, String chave, UUID origemId) {
        UUID id = UUID.randomUUID();
        var decisao = lerDecisao(registro.decisao());
        if (formularioRepository.inserirSeAusente(id, dados, chave, origemId,
                decisao == null ? null : decisao.name(), registro.autorizacaoContato()) == 0) {
            return Optional.empty();
        }

        var formulario = formularioRepository.findById(id).orElseThrow();
        if (!StringUtils.hasText(registro.nome()) || !StringUtils.hasText(registro.telefone())) {
            formulario.registrarTriagem(StatusTriagem.DADOS_INSUFICIENTES);
            return Optional.of(formulario.getStatusTriagem());
        }
        try {
            normalizadorTelefone.normalizar(registro.telefone());
        } catch (TelefoneInvalidoException excecao) {
            formulario.registrarTriagem(StatusTriagem.NUMERO_INCORRETO);
            return Optional.of(formulario.getStatusTriagem());
        }
        if (!StringUtils.hasText(registro.decisao())) {
            formulario.registrarTriagem(StatusTriagem.DECISAO_AUSENTE);
            return Optional.of(formulario.getStatusTriagem());
        }
        if (decisao == null) {
            formulario.registrarTriagem(StatusTriagem.DECISAO_INVALIDA);
            return Optional.of(formulario.getStatusTriagem());
        }
        triarImportado(formulario, registro);
        return Optional.of(formulario.getStatusTriagem());
    }

    private UUID resolverOrigem(RegistroExcel registro, OrigemFormulario padrao,
            List<OrigemFormularioResponse> disponiveis) {
        String nome = registro.origem();
        String tipo = registro.tipoOrigem();
        if (!StringUtils.hasText(nome) && StringUtils.hasText(registro.culto())) {
            nome = registro.culto();
            tipo = TipoOrigemFormulario.CULTO.name();
        }
        if (!StringUtils.hasText(nome)) {
            if (padrao == null) {
                throw new OrigemFormularioInvalidaException();
            }
            return padrao.getId();
        }

        String nomeBusca = nome.strip();
        String tipoBusca = StringUtils.hasText(tipo) ? tipo.strip() : null;
        var candidatos = disponiveis.stream()
                .filter(origem -> origem.nome().equalsIgnoreCase(nomeBusca))
                .filter(origem -> tipoBusca == null || origem.tipo().name().equalsIgnoreCase(tipoBusca))
                .toList();
        if (candidatos.size() != 1) {
            throw new OrigemFormularioInvalidaException();
        }
        return candidatos.getFirst().id();
    }

    @Transactional(readOnly = true)
    public Page<FormularioResponse> listarSemOrigem(Pageable pagina) {
        return formularioRepository.findAllByOrigemIdIsNull(pagina).map(formularioMapper::paraResposta);
    }

    @Transactional
    public FormularioResponse corrigirOrigem(UUID id, UUID origemId, UUID responsavelId) {
        origemFormularioService.buscarParaFormulario(origemId);
        var formulario = formularioRepository.buscarParaAtualizar(id).orElseThrow(FormularioNaoEncontradoException::new);
        if (formulario.getOrigemId() != null) throw new org.springframework.web.server.ResponseStatusException(
                org.springframework.http.HttpStatus.CONFLICT, "Origem já atribuída.");
        var anteriores = jsonMapper.writeValueAsString(java.util.Map.of(
                "origemId", "null", "tipoDecisao",
                formulario.getTipoDecisao() == null ? "" : formulario.getTipoDecisao().name()));
        var novos = jsonMapper.writeValueAsString(java.util.Map.of(
                "origemId", origemId.toString(), "tipoDecisao",
                formulario.getTipoDecisao() == null ? "" : formulario.getTipoDecisao().name()));
        formularioRepository.registrarCorrecao(id, anteriores, novos, responsavelId);
        formulario.atribuirOrigemLegada(origemId);
        return formularioMapper.paraResposta(formulario);
    }

    @Transactional
    public FormularioResponse corrigir(UUID id, CorrigirFormularioRequest requisicao, UUID responsavelId) {
        origemFormularioService.buscarParaFormulario(requisicao.origemId());
        var formulario = formularioRepository.buscarParaAtualizar(id)
                .orElseThrow(FormularioNaoEncontradoException::new);
        var contatoAtual = formulario.getContato();
        var atendimentoAtual = formulario.getAtendimento();
        boolean eraRecorrente = formulario.isRecorrente();

        Map<String, Object> novosDados = new LinkedHashMap<>();
        var dadosAnteriores = formulario.getDadosCorrigidos() == null
                ? jsonMapper.readTree(formulario.getDadosOriginais())
                : jsonMapper.readTree(formulario.getDadosCorrigidos());
        if (dadosAnteriores.isObject()) {
            for (var campo : dadosAnteriores.properties()) {
                novosDados.put(campo.getKey(), campo.getValue());
            }
        }
        boolean autorizacaoContato = requisicao.autorizacaoContato() == null
                ? formulario.isAutorizacaoContato()
                : requisicao.autorizacaoContato();
        novosDados.put("Nome", requisicao.nome().strip());
        novosDados.put("Telefone", requisicao.telefone().strip());
        novosDados.put("Conversão ou Reconciliação", requisicao.tipoDecisao().getDescricao());
        novosDados.put("Autorização para contato", autorizacaoContato ? "Sim" : "Não");

        String anteriores = jsonMapper.writeValueAsString(dadosAnteriores);
        String corrigidos = jsonMapper.writeValueAsString(novosDados);
        formularioRepository.registrarCorrecao(id, anteriores, corrigidos, responsavelId);
        formulario.corrigir(corrigidos, requisicao.origemId(), requisicao.tipoDecisao(), autorizacaoContato);
        if (contatoAtual != null && atendimentoAtual != null) {
            formulario.vincular(contatoAtual, atendimentoAtual, eraRecorrente);
            return formularioMapper.paraResposta(formulario);
        }
        formulario.registrarTriagem(StatusTriagem.PENDENTE);

        try {
            String telefone = normalizadorTelefone.normalizar(requisicao.telefone());
            vincularContato(formulario, requisicao.nome().strip(), telefone, null, null,
                    formulario.isAutorizacaoContato(),
                    formulario.getOrigemRegistro().equals("IMPORTACAO")
                            ? OrigemCadastroContato.IMPORTACAO
                            : OrigemCadastroContato.FORMULARIO, eraRecorrente);
        } catch (TelefoneInvalidoException excecao) {
            formulario.alterarStatusTriagem(StatusTriagem.NUMERO_INCORRETO);
        }
        return formularioMapper.paraResposta(formulario);
    }

    @Transactional
    public FormularioResponse reprocessar(UUID id) {
        var formulario = formularioRepository.buscarParaAtualizar(id)
                .orElseThrow(FormularioNaoEncontradoException::new);
        if (formulario.getStatusTriagem() == StatusTriagem.VINCULADO) {
            return formularioMapper.paraResposta(formulario);
        }
        formulario.registrarTriagem(StatusTriagem.PENDENTE);
        if (formulario.getTipoDecisao() == null) {
            formulario.alterarStatusTriagem(StatusTriagem.DECISAO_AUSENTE);
            return formularioMapper.paraResposta(formulario);
        }
        if (formulario.getOrigemId() == null) {
            throw new OrigemFormularioInvalidaException();
        }
        origemFormularioService.buscarParaFormulario(formulario.getOrigemId());
        var dados = jdbc.sql("""
                SELECT COALESCE(dados_corrigidos, dados_originais) ->> 'Nome' AS nome,
                       COALESCE(dados_corrigidos, dados_originais) ->> 'Telefone' AS telefone,
                       COALESCE(dados_corrigidos, dados_originais) ->> 'Idade' AS idade,
                       COALESCE(dados_corrigidos, dados_originais) ->> 'Bairro' AS bairro
                FROM formularios WHERE id = :id
                """).param("id", id).query((rs, row) -> new DadosFormulario(
                rs.getString("nome"), rs.getString("telefone"), rs.getString("idade"), rs.getString("bairro"))).single();
        if (!StringUtils.hasText(dados.nome()) || !StringUtils.hasText(dados.telefone())) {
            formulario.alterarStatusTriagem(StatusTriagem.DADOS_INSUFICIENTES);
            return formularioMapper.paraResposta(formulario);
        }
        try {
            vincularContato(formulario, dados.nome().strip(), normalizadorTelefone.normalizar(dados.telefone()),
                    extrairIdade(dados.idade()), dados.bairro(), formulario.isAutorizacaoContato(),
                    formulario.getOrigemRegistro().equals("IMPORTACAO")
                            ? OrigemCadastroContato.IMPORTACAO
                            : OrigemCadastroContato.FORMULARIO, formulario.isRecorrente());
        } catch (TelefoneInvalidoException excecao) {
            formulario.alterarStatusTriagem(StatusTriagem.NUMERO_INCORRETO);
        }
        return formularioMapper.paraResposta(formulario);
    }

    private record DadosFormulario(String nome, String telefone, String idade, String bairro) {
    }

    private void triarImportado(Formulario formulario, RegistroExcel registro) {
        if (!StringUtils.hasText(registro.nome()) || !StringUtils.hasText(registro.telefone())) {
            formulario.registrarTriagem(StatusTriagem.DADOS_INSUFICIENTES);
            return;
        }

        String telefone;
        try {
            telefone = normalizadorTelefone.normalizar(registro.telefone());
        } catch (TelefoneInvalidoException excecao) {
            formulario.registrarTriagem(StatusTriagem.NUMERO_INCORRETO);
            return;
        }

        String nome = registro.nome().strip();
        String bairro = StringUtils.hasText(registro.bairro()) ? registro.bairro().strip() : null;
        vincularContato(formulario, nome, telefone, extrairIdade(registro.idade()), bairro,
                registro.autorizacaoContato(), OrigemCadastroContato.IMPORTACAO, null);
    }

    private void vincularContato(Formulario formulario, String nome, String telefone, Short idade, String bairro,
            boolean autorizacaoContato, OrigemCadastroContato origemCadastro, Boolean recorrenteOverride) {
        int inserido = contatoRepository.inserirSeTelefoneDisponivel(
                nome, telefone, idade, bairro, autorizacaoContato, origemCadastro.name());

        var encontrado = contatoRepository.findByTelefone(telefone).orElseThrow();
        var contato = contatoRepository.buscarPorIdParaAtualizar(encontrado.getId()).orElseThrow();
        if (inserido == 0 && recorrenteOverride == null) {
            formulario.marcarRecorrente();
        }
        if (contato.getNome().equalsIgnoreCase(nome)) {
            atendimentoRepository.abrirSeAusente(contato.getId());
            var atendimento = atendimentoRepository.buscarAtivoPorContato(contato.getId()).orElseThrow();
            formulario.vincular(contato, atendimento, recorrenteOverride == null ? inserido == 0 : recorrenteOverride);
        } else {
            formulario.registrarTriagem(StatusTriagem.TELEFONE_EM_USO);
        }
    }

    private static TipoDecisao lerDecisao(String valor) {
        if (!StringUtils.hasText(valor)) {
            return null;
        }
        String normalizado = java.text.Normalizer.normalize(valor, java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "").strip().toLowerCase(java.util.Locale.ROOT);
        if (normalizado.contains("convers") || normalizado.contains("convert")) {
            return TipoDecisao.CONVERSAO;
        }
        if (normalizado.contains("reconcil")) {
            return TipoDecisao.RECONCILIACAO;
        }
        return null;
    }

    private static Short extrairIdade(String valor) {
        if (!StringUtils.hasText(valor)) {
            return null;
        }
        try {
            short idade = Short.parseShort(valor.strip());
            return idade >= 0 ? idade : null;
        } catch (NumberFormatException excecao) {
            return null;
        }
    }

    private static String chaveImportacao(RegistroExcel registro, String dados, Map<String, Integer> ocorrencias) {
        if (StringUtils.hasText(registro.identificador())) {
            return "id:" + resumo(registro.identificador().strip());
        }

        String resumoLinha = resumo(dados);
        int ocorrencia = ocorrencias.merge(resumoLinha, 1, Integer::sum);
        return "linha:" + resumoLinha + ":" + ocorrencia;
    }

    private static String resumo(String valor) {
        try {
            byte[] dados = valor.getBytes(StandardCharsets.UTF_8);
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(dados));
        } catch (NoSuchAlgorithmException excecao) {
            throw new IllegalStateException("SHA-256 indisponível.", excecao);
        }
    }
}
