# Consolidação

O módulo recebe fichas de consolidação da Igreja Batista Imagine, vincula contatos, acompanha atendimentos e reúne indicadores. O n8n opera o primeiro contato no WhatsApp. A aplicação guarda eventos e marcos do atendimento. A equipe conversa pelo WhatsApp Business ou WhatsApp Web.

- [Fluxo e regras](#fluxo-e-regras)
- [Estrutura e tabelas](#estrutura-e-tabelas)
- [Rotas da API](#rotas-da-api)
- [Exemplos de requisição](#exemplos-de-requisição)
- [Exemplos de resposta](#exemplos-de-resposta)
- [Testes e manutenção](#testes-e-manutenção)

## Fluxo e regras

1. O formulário público consulta as origens ativas e envia o UUID escolhido. Nome, telefone, origem e `tipoDecisao` são os únicos campos da submissão; a decisão aceita `CONVERSAO` ou `RECONCILIACAO`. A submissão representa um pedido informado de acompanhamento pelo WhatsApp, com autorização obtida na coleta e registrada internamente, sem campo adicional.
2. A API preserva os dados originais, normaliza o telefone para E.164 e mantém um único contato por telefone. Um telefone associado a outro nome gera `TELEFONE_EM_USO` na triagem. O protocolo público permanece limitado ao ID; a consulta autenticada informa decisão, origem, data, recorrência e atendimento associado.
3. Um contato pode ter vários atendimentos históricos e apenas um ativo. Uma nova submissão de contato existente é registrada como recorrente e associada ao atendimento ativo; sem atendimento ativo, abre um novo. Não reinicia o primeiro disparo do contato.
4. O primeiro disparo só é automático para contatos provenientes de formulário/importação, com telefone válido, autorização registrada e sem pendências de triagem. A submissão pública registra a autorização obtida na coleta; a importação exige confirmação afirmativa na planilha. Contatos manuais permanecem inelegíveis e registros antigos não são autorizados retroativamente. Recorrência e reserva no contato impedem repetir o disparo inicial. O n8n continua a reservar e registrar os resultados; os workflows não são alterados.
5. A equipe pode corrigir dados e reprocessar formulários com triagem, iniciar acompanhamento manual e, quando a falha for confirmada como elegível, solicitar outra tentativa. Cada tentativa e evento permanece no histórico. Eventos atrasados são associados à tentativa original e não reabrem atendimentos finalizados.
6. O relatório aplica os filtros de data/origem e separa formulários, contatos novos/recorrentes, atendimentos, tentativas/falhas, acompanhamento manual e pendências. Uma entrega comprova envio e uma leitura comprova envio e entrega.

### Origens e triagem

- As categorias são `CULTO` (cultos e conferências), `GI` (grupos de integração), `EVENTO` (ações externas) e `BALCAO_CONEXAO`. O catálogo público exibe somente origens ativas. Nome e tipo são únicos na combinação, sem distinção de maiúsculas no nome.
- A triagem pode estar `PENDENTE`, `VINCULADO`, `DADOS_INSUFICIENTES`, `NUMERO_INCORRETO`, `TELEFONE_EM_USO`, `DECISAO_AUSENTE` ou `DECISAO_INVALIDA`. A importação pode registrar linhas incompletas para correção e reprocessamento pela equipe.
- Registros anteriores à V9 podem ter `origemId: null`. A secretaria pode listar essas pendências e atribuir uma origem ativa uma única vez. Desativar uma origem preserva os vínculos existentes.
- A autorização de contato é armazenada como `autorizacaoContato`. No formulário público, o próprio envio representa o pedido informado de acompanhamento pelo WhatsApp e a autorização obtida na coleta; a API registra essa autorização na ficha e no contato vinculado. A importação requer resposta afirmativa explícita. Cadastros manuais e registros antigos não são autorizados automaticamente.

### Importação Excel

A primeira aba de um arquivo `.xlsx` deve ter cabeçalhos identificáveis para nome e telefone, como `Nome e Sobrenome` e `Telefone WhatsApp`. Também são reconhecidos identificadores como `Submission ID`, e podem existir colunas de idade e bairro. A API conserva as colunas originais e ignora linhas vazias. O arquivo aceita até 10 MB e 10.000 linhas de dados. Cabeçalhos duplicados ou ambíguos, dados em coluna sem título e arquivos com macros são rejeitados.

`Origem` identifica uma opção ativa do catálogo. `Tipo de origem` pode desambiguar nomes iguais. `Qual culto?` é interpretado na categoria `CULTO` quando `Origem` não foi informada. Se a linha não indicar uma origem, use o campo multipart `origemId` como padrão. `Conversão ou Reconciliação` informa a decisão; uma decisão ausente/inválida fica em triagem. A autorização só é concedida por uma resposta afirmativa explícita na planilha. Uma origem inválida ou ambígua interrompe a importação antes de persistir linhas.

A reimportação usa o identificador de origem quando disponível. Sem identificador, usa o hash da linha e o número de ocorrências iguais no arquivo. A resposta conta apenas as linhas novas em `resultados` e indica as já conhecidas em `jaImportados`.

### Atendimento e WhatsApp

| Estado | Valores e significado |
| --- | --- |
| `status` do atendimento | `AGUARDANDO_CONTATO` antes da reserva, `AGUARDANDO_ENTREGA` após o aceite, `AGUARDANDO_RESPOSTA` após entrega ou leitura, `EM_ATENDIMENTO` em atendimento, `CONCLUIDO` ou `ENCERRADO` na finalização. |
| `statusPrimeiroEnvio` | `PENDENTE` disponível para reserva, `EM_ENVIO` reservado, `ACEITO` aceito pelo provedor, `ENVIADO`, `ENTREGUE`, `LIDO` ou `FALHA` conforme eventos e resultados. |

Os estados `AGUARDANDO_*` são controlados pela aplicação. A rota de atualização permite avançar manualmente para `EM_ATENDIMENTO`, `CONCLUIDO` ou `ENCERRADO`. A finalização aceita motivo opcional e preserva o estado diante de eventos posteriores. O horário do aceite e os horários dos eventos são campos distintos.

O atendimento manual requer contato utilizável e bloqueia disparos automáticos pendentes; se houver disparo em processamento, a API retorna conflito. A abertura do WhatsApp não altera o status. Nova tentativa exige autorização, atendimento ativo, falha permitida, ausência de eventos de entrega/leitura/resposta e de acompanhamento manual. Não há reenvio automático. `permiteNovoDisparo` representa a elegibilidade efetiva do atendimento e da tentativa mais recente.

O histórico de tentativas apresenta o status, o motivo simplificado em português, a orientação e `permiteNovoDisparo`. Esse booleano representa a elegibilidade efetiva do atendimento, não apenas a permissão pelo código, e só pode ser verdadeiro para a tentativa mais recente. O código e a descrição original da Meta permanecem armazenados internamente e não são expostos nessa resposta. A classificação não conclui que o número não tenha WhatsApp apenas pelo código `131026`; códigos desconhecidos também permanecem bloqueados.

| Código(s) | Significado resumido | Nova tentativa |
| --- | --- | --- |
| `130429`, `131000`, `131016` | Limite de envio ou falha temporária reportada pela Meta | A solicitação manual pode ser permitida após confirmar a falha e aguardar a condição se normalizar. Não há reenvio automático. |
| `131009`, `131008`, `100` | Valor de parâmetro inválido, parâmetro ausente ou não aceito | Bloqueada até corrigir a solicitação. `131009` não indica, por si só, telefone inválido. |
| `131021`, `131026`, `130403` | Números iguais, entrega não realizada ou destinatário bloqueado | Bloqueada até verificar/corrigir a condição. `131026` pode ter diferentes causas e não confirma sozinho que o número não tenha WhatsApp. |
| `131042`, `134011` | Problema de pagamento ou termos do WhatsApp Payments pendentes | Bloqueada até resolver a condição da conta. |
| `368`, `131031`, `131048`, `131049`, `131050`, `131056` | Restrição da conta/número, proteção de engajamento, opção do destinatário ou limite entre números | Bloqueada; seguir a orientação específica e respeitar eventuais períodos de espera. |
| `131047` | Janela de atendimento de 24 horas encerrada | Bloqueada para repetição; usar uma mensagem modelo aprovada. |
| `132000`, `132001`, `132005`, `132007`, `132012`, `132015`, `132016` | Parâmetros, aprovação, formato, conteúdo ou qualidade do modelo | Bloqueada até corrigir ou substituir o modelo. |
| `131005`, `0`, `3`, `10`, `190`, `200`, `131037`, `131045`, `133010` | Permissão/autenticação ou configuração/registro da conta e do número | Bloqueada até corrigir o acesso ou a configuração. |
| Outros códigos | Causa não classificada | Bloqueada; consultar a descrição original internamente. |

As descrições e orientações seguem a [documentação oficial da Meta](https://developers.facebook.com/documentation/business-messaging/whatsapp/support/error-codes). A solicitação de nova tentativa continua manual em `POST /api/v1/atendimentos/{id}/primeiro-disparo/nova-tentativa`. Não informe um código de falha para timeout ou outro resultado incerto: mantenha a reserva em processamento até conciliar a resposta ou receber confirmação por evento.

Na resposta recebida, a API tenta encontrar um único contato pelo telefone. Ela consegue considerar números brasileiros sem o nono dígito e evita vincular a resposta quando o telefone é ambíguo. O primeiro disparo usa bloqueio transacional, e repetir eventos ou o mesmo resultado de reserva é idempotente. Um status que chega antes de o identificador Meta ser associado ao disparo fica pendente para processamento posterior. Consulte o [guia dos workflows](../../integracoes/n8n/consolidacao/README.md) para configuração, credenciais e verificação do webhook.

## Estrutura e tabelas

| Camada ou grupo | Classes e responsabilidade |
| --- | --- |
| Formulários e origens | `FormularioController`, `FormularioService`, `OrigemFormularioService`, `ImportadorExcel` e `FormularioMapper`. |
| Contatos | `ContatoController`, `ContatoService`, `NormalizadorTelefone` e `ContatoMapper`. |
| Atendimento | `AtendimentoController`, `AtendimentoService`, `AtendimentoMapper` e `Atendimento`. |
| WhatsApp | `PrimeiroDisparoController`, `EventoWhatsappController`, `RespostaWhatsappController` e respectivos services. `ValidadorNumeroWhatsapp` confere o número comercial. |
| Relatórios | `RelatorioController` e `RelatorioService`. A consulta usa `JdbcClient` em transação de leitura. |
| Persistência e contrato | `entity/`, `enums/` e `repository/` mapeiam estados e dados. `dto/request/` e `dto/response/` definem os formatos HTTP. |
| Fronteiras globais | `config.IntegracaoN8nConfig` verifica `X-Integracao-Token`. `config.SegurancaConfig` verifica a sessão da equipe. `exception.ApiExceptionHandler` traduz erros do módulo para HTTP. |

| Tabela | Relacionamentos e campos relevantes |
| --- | --- |
| `origens_formulario` | Catálogo com `id`, `nome`, `tipo`, `ordem` e `ativa`. Uma origem pode ser referenciada por muitos formulários. |
| `formularios` | `dados_originais`, `dados_corrigidos`, decisão, recorrência, triagem e vínculos por chaves estrangeiras; `chave_importacao` deduplica Excel. |
| `contatos` | Pessoa com telefone único, autorização explícita e origem de cadastro. `primeiro_disparo_reservado_em` impede reiniciar o primeiro disparo em atendimentos posteriores. |
| `atendimentos` | Histórico por contato; índice único parcial permite somente um atendimento não finalizado. Guarda estado, início manual, reserva corrente e motivo da finalização. |
| `tentativas_primeiro_disparo` | Histórico independente de reservas/tentativas por contato, com identificador Meta, estado e detalhes originais/simplificados de falha. |
| `eventos_whatsapp` | Eventos idempotentes, códigos/descrições/categoria de falha e data/hora original. Eventos de tentativas antigas não alteram o atendimento atual. |
| `historico_correcao_contato`, `historico_correcao_formulario` | Dados anteriores/novos, responsável e data/hora de cada correção. |

## Rotas da API

A URL padrão é `http://localhost:8083`. **Equipe** indica ADMIN ou SECRETARIA com `Authorization: Bearer <accessToken>` em cada chamada. O perfil USUARIO recebe `403` ao tentar acessar uma rota da equipe. **n8n** indica autenticação exclusiva com `X-Integracao-Token`. Origem e protocolo públicos dispensam login. Envie `Content-Type: application/json` em rotas com corpo, salvo a importação multipart. Uma resposta `204` vem sem corpo.

O [OpenAPI](../openapi.json) descreve os contratos para clientes HTTP. Para chamadas manuais, use dados fictícios; os callbacks n8n são simulados e não enviam mensagens reais.

Nas rotas da equipe, `401` indica JWT ausente, inválido ou vencido e `403` indica perfil insuficiente. Nas rotas n8n, token de integração ausente ou inválido retorna `401`. Os erros de controller normalmente usam `application/problem+json`. Datas de entidade usam ISO-8601. A integração manda horário Unix em segundos como string. Os parâmetros `id`, `origemId`, `contatoId` e `reservaId`, quando presentes, são UUIDs.

Nas rotas paginadas, `page`, `size` e `sort` são opcionais. `page` começa em 0. `size` tem padrão 10 e limite 100. `sort` usa `campo,asc` ou `campo,desc` e é repetível. `content` e `page` formam a resposta. O [OpenAPI](../openapi.json) detalha os esquemas.

### Formulários e origens

| Método e rota | Finalidade e acesso | Parâmetros e entrada | Sucesso | Outros erros |
| --- | --- | --- | --- | --- |
| `POST /api/v1/formularios` | Receber submissão. Público. | JSON somente com `nome` não vazio de até 200 caracteres, `telefone` válido de até 40 caracteres, `origemId` ativa e `tipoDecisao` obrigatório. A autorização é obtida na coleta e registrada internamente, sem campo próprio. [Exemplo](#submissão-pública). | `201` [Protocolo](#protocolo) e `Location` | `400` dados ou origem inválidos. |
| `GET /api/v1/formularios` | Listar submissões. Equipe. | Paginação e `status` de triagem opcional. Sem corpo. Por padrão, ordem decrescente em `importadoEm` e desempate por `id`. | `200` [Página](#página) de [Formulário](#formulário) | `400` query inválida. |
| `GET /api/v1/formularios/{id}` | Consultar submissão. Equipe. | UUID obrigatório na rota. Sem corpo. | `200` [Formulário](#formulário) | `400` UUID inválido, `404` ausente. |
| `GET /api/v1/formularios/sem-origem` | Listar legado sem origem. Equipe. | Paginação opcional, por `id` em ordem crescente por padrão. Sem corpo. | `200` [Página](#página) de [Formulário](#formulário), com `origemId` nulo | `400` query inválida. |
| `PATCH /api/v1/formularios/{id}/origem` | Vincular origem ao legado. Equipe. | UUID obrigatório na rota e `origemId` de origem ativa obrigatório. [Exemplo](#origem). | `200` [Formulário](#formulário) | `400` dados ou origem inválidos, `404` formulário ausente, `409` origem já atribuída. |
| `PATCH /api/v1/formularios/{id}/corrigir` | Corrigir dados e registrar auditoria. ADMIN/SECRETARIA. | Nome, telefone, origem ativa e decisão obrigatórios; autorização opcional. | `200` [Formulário](#formulário) | `400` dados/origem inválidos, `404` ausente. |
| `POST /api/v1/formularios/{id}/reprocessar` | Reprocessar triagem após correção. ADMIN/SECRETARIA. | UUID obrigatório na rota. Sem corpo. | `200` [Formulário](#formulário) | `400` dados/origem inválidos, `404` ausente. |
| `POST /api/v1/formularios/importacoes` | Importar Excel. Equipe. | `multipart/form-data` com `arquivo` `.xlsx` obrigatório e `origemId` opcional, conforme as regras de importação. [Exemplo](#importação). | `200` [Resumo de importação](#resumo-de-importação) | `400` planilha ou origem inválida, `413` requisição excede o limite, `415` formato de conteúdo não aceito. |
| `GET /api/v1/formularios/origens` | Listar origens ativas. Público. | Query `tipo` opcional. Sem corpo. | `200` [Lista de origens](#lista-de-origens) | `400` categoria inválida. |
| `GET /api/v1/formularios/origens/administracao` | Listar origens ativas e inativas. Equipe. | Sem parâmetros ou corpo. | `200` [Lista de origens](#lista-de-origens) | — |
| `GET /api/v1/formularios/origens/{id}` | Consultar origem por UUID. Equipe. | UUID obrigatório na rota. Sem corpo. | `200` [Origem cadastrada](#origem-cadastrada) | `400` UUID inválido, `404` origem ausente. |
| `POST /api/v1/formularios/origens` | Criar origem. Equipe. | JSON com `nome` não vazio de até 200 caracteres e `tipo` válidos, ambos obrigatórios. [Exemplo](#origem). | `201` [Origem cadastrada](#origem-cadastrada) e `Location` | `400` dados inválidos, `409` nome e categoria em uso. |
| `PATCH /api/v1/formularios/origens/{id}/ativa` | Ativar ou desativar origem. Equipe. | UUID obrigatório na rota e `ativa` booleano obrigatório no JSON. [Exemplo](#origem). | `200` [Origem cadastrada](#origem-cadastrada) com estado atualizado | `400` dados inválidos, `404` origem ausente. |

### Contatos e atendimentos

| Método e rota | Finalidade e acesso | Parâmetros e entrada | Sucesso | Outros erros |
| --- | --- | --- | --- | --- |
| `GET /api/v1/contatos` | Listar contatos. Equipe. | Paginação opcional. Sem corpo. Ordem padrão por nome e ID. | `200` [Página](#página) de [Contato](#contato-cadastrado) | `400` query inválida. |
| `POST /api/v1/contatos` | Cadastrar contato manualmente. Equipe. | `nome` e `telefone` obrigatórios, `idade` inteira não negativa e `bairro` opcionais. [Exemplo](#contato). | `201` [Contato](#contato-cadastrado) e `Location` | `400` dados ou telefone inválidos, `409` telefone em uso. |
| `GET /api/v1/contatos/{id}` | Consultar contato por UUID. Equipe. | UUID obrigatório na rota. Sem corpo. | `200` [Contato](#contato-cadastrado) | `400` UUID inválido, `404` ausente. |
| `GET /api/v1/contatos/por-telefone` | Consultar contato por telefone. Equipe. | Query `telefone` obrigatória. Codifique `+` como `%2B`. Sem corpo. | `200` [Contato](#contato-cadastrado) | `400` telefone inválido, `404` ausente. |
| `PUT /api/v1/contatos/{id}` | Atualizar contato. Equipe. | UUID obrigatório na rota. Mesmo JSON do cadastro. Idade ou bairro omitido fica vazio. [Exemplo](#contato). | `200` [Contato](#contato-cadastrado) | `400` dados ou telefone inválidos, `404` ausente, `409` telefone em uso. |
| `GET /api/v1/contatos/{id}/atendimentos` | Consultar histórico do contato. Equipe. | UUID obrigatório na rota. Sem corpo. | `200` Lista de [Atendimentos](#atendimento) | `404` contato ausente. |
| `GET /api/v1/contatos/{id}/primeiro-disparo/tentativas` | Consultar histórico de tentativas e falhas. Equipe. | UUID obrigatório na rota. Sem corpo. | `200` lista com status, motivo e orientação em português, além da elegibilidade efetiva para solicitar novo disparo | `404` contato ausente. |
| `GET /api/v1/atendimentos` | Listar atendimentos. Equipe. | Paginação e `status` de atendimento opcionais. Sem corpo. Ordem padrão decrescente por `criadoEm` e `id`. | `200` [Página](#página) de [Atendimento](#atendimento) | `400` query inválida. |
| `GET /api/v1/atendimentos/{id}` | Consultar atendimento por UUID. Equipe. | UUID obrigatório na rota. Sem corpo. | `200` [Atendimento](#atendimento) | `400` UUID inválido, `404` ausente. |
| `PATCH /api/v1/atendimentos/{id}/status` | Alterar estado do atendimento. Equipe. | UUID obrigatório na rota e `status` obrigatório no JSON. `motivo` opcional, até 500 caracteres, somente na finalização. [Exemplo](#finalização). | `200` [Atendimento](#atendimento) | `400` corpo inválido, `404` ausente, `409` transição ou motivo incompatível, inclusive reabertura. |
| `POST /api/v1/atendimentos/{id}/iniciar-manualmente` | Iniciar acompanhamento sem exigir correção ou nova tentativa. ADMIN/SECRETARIA. | UUID obrigatório na rota. Sem corpo. | `200` [Atendimento](#atendimento), com responsável/data e motivo de bloqueio do disparo | `404` ausente, `409` disparo em processamento ou contato inutilizável. |
| `POST /api/v1/atendimentos/{id}/primeiro-disparo/nova-tentativa` | Solicitar nova tentativa manual. ADMIN/SECRETARIA. | UUID obrigatório na rota. Sem corpo. | `200` [Atendimento](#atendimento), atualizado com elegibilidade | `404` ausente, `409` tentativa não elegível. |

### Relatório e integração

| Método e rota | Finalidade e acesso | Parâmetros e entrada | Sucesso | Outros erros |
| --- | --- | --- | --- | --- |
| `GET /api/v1/relatorios/resumo` | Consultar indicadores. Equipe. | Query opcional com `inicio` e `fim` inclusivos em `YYYY-MM-DD`, `tipo` de origem e `origemId`. `fim` assume hoje em Brasília. `inicio` assume 29 dias antes do fim. Sem corpo. | `200` [Relatório](#relatório) | `400` parâmetros inválidos, datas invertidas ou intervalo maior que 367 dias inclusivos. |
| `POST /api/v1/integracoes/n8n/primeiro-disparo/reservas` | Reservar envio inicial. n8n. | Corpo JSON obrigatório com `contatoId` opcional. Passe `{}` para tentar o próximo pendente. A resposta inclui `nome` para preencher a variável `{{1}}` do template, além de IDs e telefone. [Exemplo](#integração). | `201` [Reserva](#reserva) ou `204` se indisponível | `400` corpo ou UUID inválido. |
| `PUT /api/v1/integracoes/n8n/primeiro-disparo/reservas/{reservaId}/resultado` | Registrar aceitação ou falha confirmada. n8n. | UUID obrigatório na rota e JSON com `metaMessageId` de até 512 caracteres ou `codigoFalha` Meta de 1 a 20 dígitos. Exatamente um dos dois deve ter valor válido. `descricaoFalhaOriginal` é opcional e limitada a 2.000 caracteres. Não informe falha em timeout ou resultado incerto; mantenha a reserva em processamento até conciliar a resposta ou receber confirmação por evento. [Exemplo](#integração). | `204` sem corpo | `400` dados inválidos, `404` reserva desconhecida, `409` resultado diferente ou ID Meta já ligado a outro disparo. |
| `POST /api/v1/integracoes/n8n/whatsapp/eventos` | Registrar status do primeiro envio. n8n. | `metaMessageId`, `status` e `timestamp` obrigatórios. `telefone`, `codigoFalha` e `descricaoFalhaOriginal` opcionais; a descrição aceita até 4.000 caracteres. `phoneNumberId` obrigatório se a API configura um número comercial. [Exemplo](#integração). | `204` sem corpo, inclusive em repetição | `400` dados inválidos ou número comercial não autorizado. |
| `POST /api/v1/integracoes/n8n/whatsapp/respostas` | Registrar resposta da pessoa. n8n. | `metaMessageId`, `telefone` e `timestamp` obrigatórios. `phoneNumberId` obrigatório se a API configura um número comercial. [Exemplo](#integração). | `204` sem corpo, inclusive sem conta correspondente | `400` dados inválidos ou número comercial não autorizado. |

Para status, use `sent`, `delivered`, `read` ou `failed`. Nos dois endpoints de eventos, `metaMessageId` admite até 512 caracteres e `timestamp` deve ter de 1 a 12 dígitos. Em `/whatsapp/eventos`, `telefone` admite até 32 caracteres, `codigoFalha` de 1 a 20 dígitos e `descricaoFalhaOriginal` até 4.000 caracteres. Em `/whatsapp/respostas`, `telefone` tem de 8 a 15 dígitos, com `+` opcional. `phoneNumberId` admite até 64 caracteres. Um `204` confirma a recepção, e o vínculo com atendimento precisa ser verificado na consulta autenticada.

### Postman

Não há uma coleção Postman dedicada no workspace. Importe [docs/openapi.json](../openapi.json) no Postman para explorar os contratos; configure `http://localhost:8083` como servidor, Bearer JWT nas rotas de gestão e `X-Integracao-Token` nas rotas do n8n. Não salve credenciais reais nem dados pessoais em arquivos de requisição versionados.

## Exemplos de requisição

Todos os dados abaixo são fictícios. Use `origemId` do catálogo, `contatoId` do cadastro e `reservaId` retornado pela reserva do seu ambiente.

### Submissão pública

```json
{"nome":"Pessoa Teste","telefone":"+5511961234567","origemId":"00000000-0000-4000-8000-000000000002","tipoDecisao":"CONVERSAO"}
```

### Origem

**Cadastrar uma origem**

```json
{"nome":"Ação de Teste","tipo":"EVENTO"}
```

**Ativar ou desativar uma origem**

```json
{"ativa":false}
```

**Vincular origem a formulário legado**

```json
{"origemId":"00000000-0000-4000-8000-000000000002"}
```

### Importação

O upload usa partes `arquivo` e, quando necessário, `origemId`. Exemplo para terminal com `curl`.

```bash
curl -X POST http://localhost:8083/api/v1/formularios/importacoes \
  -H 'Authorization: Bearer TOKEN_ILUSTRATIVO' \
  -F 'arquivo=@formularios.xlsx' \
  -F 'origemId=00000000-0000-4000-8000-000000000002'
```

### Contato

```json
{"nome":"Pessoa Teste","telefone":"+5511961234567","idade":35,"bairro":"Bairro Exemplo"}
```

### Finalização

```json
{"status":"CONCLUIDO","motivo":"Pessoa orientada sobre as próximas atividades"}
```

### Integração

**Reserva para contato específico**

```json
{"contatoId":"00000000-0000-4000-8000-000000000003"}
```

**Aceite do provedor**

```json
{"metaMessageId":"wamid.EXEMPLO_SAIDA"}
```

**Falha do provedor**

```json
{"codigoFalha":"131047","descricaoFalhaOriginal":"Descrição original retornada pelo provedor."}
```

**Status do primeiro envio**

```json
{"metaMessageId":"wamid.EXEMPLO_SAIDA","status":"delivered","telefone":"5511961234567","timestamp":"1796392980","phoneNumberId":"ID_COMERCIAL_EXEMPLO"}
```

**Falha recebida pelo webhook**

```json
{"metaMessageId":"wamid.EXEMPLO_SAIDA","status":"failed","timestamp":"1796392980","phoneNumberId":"ID_COMERCIAL_EXEMPLO","codigoFalha":"131026","descricaoFalhaOriginal":"Descrição original retornada pelo provedor."}
```

**Resposta recebida**

```json
{"metaMessageId":"wamid.EXEMPLO_ENTRADA","telefone":"5511961234567","timestamp":"1796393040","phoneNumberId":"ID_COMERCIAL_EXEMPLO"}
```

## Exemplos de resposta

### Protocolo

`Location` aponta para a consulta autenticada do formulário. O protocolo confirma a submissão. O resultado da triagem é consultado pela equipe.

```json
{"id":"00000000-0000-4000-8000-000000000001"}
```

### Formulário

`dadosOriginais` conserva as chaves da entrada. `contatoId` pode ser nulo numa submissão ainda sem vínculo. Em legado, `origemId` também pode ser nulo.

```json
{
  "id":"00000000-0000-4000-8000-000000000001",
  "dadosOriginais":{"Origem":"Ação de Teste","Tipo de origem":"EVENTO","Nome":"Pessoa Teste","Telefone":"+5511961234567","Conversão ou Reconciliação":"Conversão","Autorização para contato":"Sim"},
  "statusTriagem":"VINCULADO",
  "contatoId":"00000000-0000-4000-8000-000000000003",
  "importadoEm":"2026-12-04T14:00:00Z",
  "origemId":"00000000-0000-4000-8000-000000000002",
  "autorizacaoContato":true
}
```

### Origem cadastrada

```json
{"id":"00000000-0000-4000-8000-000000000002","nome":"Ação de Teste","tipo":"EVENTO","ativa":true}
```

### Lista de origens

```json
[{"id":"00000000-0000-4000-8000-000000000002","nome":"Ação de Teste","tipo":"EVENTO","ativa":true}]
```

### Contato cadastrado

```json
{
  "id":"00000000-0000-4000-8000-000000000003",
  "nome":"Pessoa Teste",
  "telefone":"+5511961234567",
  "idade":35,
  "bairro":"Bairro Exemplo",
  "autorizacaoContato":false,
  "origemCadastro":"MANUAL",
  "criadoEm":"2026-12-04T14:00:00Z",
  "atualizadoEm":"2026-12-04T14:00:00Z"
}
```

### Atendimento

```json
{
  "id":"00000000-0000-4000-8000-000000000004",
  "contatoId":"00000000-0000-4000-8000-000000000003",
  "nome":"Pessoa Teste",
  "telefone":"+5511961234567",
  "status":"CONCLUIDO",
  "statusPrimeiroEnvio":"LIDO",
  "descricaoFalhaSimplificada":null,
  "orientacaoFalha":null,
  "criadoEm":"2026-12-04T14:00:00Z",
  "atualizadoEm":"2026-12-04T14:30:00Z",
  "aceitoEm":"2026-12-04T14:02:40Z",
  "primeiroEnvioEm":"2026-12-04T14:02:50Z",
  "primeiraEntregaEm":"2026-12-04T14:03:00Z",
  "primeiraLeituraEm":"2026-12-04T14:03:30Z",
  "primeiraRespostaEm":"2026-12-04T14:04:00Z",
  "encerradoEm":"2026-12-04T14:30:00Z",
  "motivoFinalizacao":"Pessoa orientada sobre as próximas atividades",
  "iniciadoManualmente":false,
  "iniciadoManualmenteEm":null,
  "iniciadoManualmentePor":null,
  "permiteNovoDisparo":false
}
```

### Tentativa de primeiro disparo com falha

```json
{
  "id":"00000000-0000-4000-8000-000000000006",
  "atendimentoId":"00000000-0000-4000-8000-000000000004",
  "status":"FALHA",
  "descricaoFalhaSimplificada":"A Meta não conseguiu entregar a mensagem. Pode haver uma condição no número, nos termos ou na versão do WhatsApp.",
  "orientacaoFalha":"Confirme por outro canal se a pessoa pode receber mensagens, aceitou os termos e atualizou o WhatsApp. O código, sozinho, não confirma que o número não tenha WhatsApp.",
  "permiteNovoDisparo":false,
  "iniciadoEm":"2026-12-04T14:00:00Z",
  "concluidoEm":"2026-12-04T14:00:01Z",
  "falhouEm":"2026-12-04T14:00:01Z"
}
```

### Página

`content` contém objetos do recurso consultado. No exemplo, o filtro não encontrou dados.

```json
{"content":[],"page":{"size":10,"number":0,"totalElements":0,"totalPages":0}}
```

### Resumo de importação

```json
{"recebidos":3,"importados":2,"jaImportados":1,"resultados":{"VINCULADO":1,"NUMERO_INCORRETO":1}}
```

### Reserva

```json
{
  "atendimentoId":"00000000-0000-4000-8000-000000000004",
  "reservaId":"00000000-0000-4000-8000-000000000005",
  "contatoId":"00000000-0000-4000-8000-000000000003",
  "telefone":"+5511961234567",
  "nome":"Pessoa Teste"
}
```

### Relatório

```json
{
  "inicio":"2026-12-01",
  "fim":"2026-12-04",
  "formularios":2,
  "contatosUnicos":1,
  "decisoes":[{"chave":"CONVERSAO","total":2},{"chave":"RECONCILIACAO","total":1}],
  "origens":[{"id":"00000000-0000-4000-8000-000000000002","nome":"Ação de Teste","tipo":"EVENTO","total":2}],
  "atendimentosPorStatus":[{"chave":"CONCLUIDO","total":1}],
  "primeiroEnvioPorStatus":[{"chave":"LIDO","total":1}],
  "atendimentosComResposta":1,
  "atendimentosComEnvio":1,
  "atendimentosComEntrega":1,
  "atendimentosComLeitura":1,
  "contatosNovos":1,
  "contatosRecorrentes":0,
  "pendenciasTriagem":0,
  "atendimentosIniciadosManualmente":0,
  "falhasPrimeiroDisparo":0,
  "novasTentativasPrimeiroDisparo":0
}
```

As listas retornam apenas grupos com dados. Um grupo sem origem legada identificada tem `id`, `nome` e `tipo` nulos.

## Testes e manutenção

- Os testes da camada web cobrem submissão, recorrência, concorrência de atendimentos/reservas, autorização, correção/reprocessamento, início manual, novas tentativas, idempotência de eventos e primeira resposta. Os cenários de origem legada em `FormularioControllerTests` preparam registros apenas no PostgreSQL isolado do Testcontainers; a restrição é restaurada depois da limpeza do fixture. `NumeroComercialWhatsappControllerTests` cobre a validação do identificador comercial no webhook e nas respostas. `ImportadorExcelTests`, `ContatoServiceTests`, `ContatoRepositoryTests` e `ContatoMapperTests` cobrem suas camadas. `SegurancaERelatorioTests` cobre indicadores e acesso. Consulte o [README do projeto](../../README.md) para o comando de validação e o relatório JaCoCo (`target/site/jacoco/index.html` após `verify`).
- No front-end, confirme o protocolo no fluxo público e use o detalhe autenticado para o resultado da triagem. Envie Bearer nas rotas da equipe e `X-Integracao-Token` somente no n8n. O [guia de usuários](../usuarios/README.md) explica sessão, permissões, paginação e erros.
- A migration desta etapa é `V15__consolidar_contatos_formularios_e_atendimentos.sql`; ela preserva linhas existentes, atribui autorização `false` por padrão, cria tentativas/auditorias e garante atendimento ativo único por índice parcial. Não altera migrations anteriores. Preserve versões e checksums aplicados. Se houver formulários legados sem origem, atribua a origem correta pela API. Depois de confirmar que nenhum registro ficou pendente, a equipe responsável pode validar a restrição criada em V9 e aplicar `NOT NULL` por um procedimento de banco revisado. Use as consultas abaixo como referência.
- Em homologação, cubra falha de envio, reserva sem candidato, webhook duplicado e resposta sem atendimento associado. A proteção do webhook, o tratamento de reservas incertas e a proteção antispam do formulário ficam em revisão para produção.

```sql
SELECT count(*) AS formularios_sem_origem FROM formularios WHERE origem_id IS NULL;

-- Somente após revisar o ambiente e confirmar a contagem igual a zero.
BEGIN;
ALTER TABLE formularios VALIDATE CONSTRAINT ck_formularios_origem_obrigatoria;
ALTER TABLE formularios ALTER COLUMN origem_id SET NOT NULL;
COMMIT;
```
