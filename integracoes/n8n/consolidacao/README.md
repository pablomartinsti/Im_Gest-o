# Workflows de Consolidação no n8n

Os exports locais são cópias sanitizadas dos workflows da Etapa 4. Eles preservam a lógica, mas estão inativos e contêm marcadores de configuração; não estão prontos para execução até que URLs, segredos e credenciais do ambiente sejam configurados. Nenhuma alteração deste guia publica workflows na instância n8n.

- [IM - 01 - Primeiro Disparo](<./IM - 01 - Primeiro Disparo.json>)
- [IM - 02 - Webhook WhatsApp](<./IM - 02 - Webhook WhatsApp.json>)
- [Importação e configuração](#importação-e-configuração)
- [Verificações de homologação](#verificações-de-homologação)

## IM - 01 - Primeiro Disparo

Arquivo: [IM - 01 - Primeiro Disparo.json](<./IM - 01 - Primeiro Disparo.json>).

O workflow tem dois gatilhos: execução manual no editor para testes técnicos e agendamento de segunda a sexta-feira às 09h. O fuso horário não está definido no nó: é configurado globalmente no Compose do n8n como `America/Sao_Paulo`.

1. Envia `{}` a `POST /api/v1/integracoes/n8n/primeiro-disparo/reservas` para reservar o próximo atendimento elegível. A resposta `201` contém `reservaId`, `atendimentoId`, `contatoId`, `telefone` e `nome`; `204` encerra normalmente quando não há reserva.
2. Envia o template aprovado `consolidacao_primeiro_contato`, em `pt_BR`, pela WhatsApp Cloud API. O telefone vem da reserva, com caracteres não numéricos removidos, e a primeira palavra de `nome` preenche a variável de texto do corpo do template.
3. Quando a Meta aceita a requisição e retorna `messages[0].id`, registra esse ID em `PUT /api/v1/integracoes/n8n/primeiro-disparo/reservas/{reservaId}/resultado`. O aceite não comprova entrega; entrega, leitura e resposta são eventos posteriores.
4. Uma falha confirmada com resposta HTTP 4xx e código numérico é registrada na mesma rota com `codigoFalha` e a descrição original, limitada a 2.000 caracteres.
5. Após registrar um resultado confirmado, volta à reserva do próximo atendimento elegível. Uma falha não dispara novamente a mensagem para o mesmo contato; eventual nova tentativa depende da solicitação manual pela API de gestão.

Resultado HTTP incerto, como timeout 504, erro de conexão ou resposta sem código numérico confirmado, segue para `Resultado Incerto` e interrompe a execução. A reserva permanece em `EM_ENVIO` para conciliação; o workflow não registra uma falha presumida nem repete a mensagem.

O fluxo não acessa o banco de dados. Toda reserva e persistência de resultado ocorre pela API Java.

## IM - 02 - Webhook WhatsApp

Arquivo: [IM - 02 - Webhook WhatsApp.json](<./IM - 02 - Webhook WhatsApp.json>).

Os gatilhos GET e POST compartilham um caminho configurável. O caminho e o token de verificação estão substituídos por marcadores no export e precisam ser definidos para cada ambiente.

### Verificação GET da Meta

O fluxo aceita a inscrição quando `hub.mode` é `subscribe` e `hub.verify_token` corresponde ao token configurado no nó. Responde com `hub.challenge` em texto e HTTP `200`; uma verificação inválida recebe HTTP `403`.

### Eventos POST

O nó de extração percorre `entry`, `changes`, `statuses` e `messages`, produzindo um item por evento:

- Eventos de status (`sent`, `delivered`, `read` e `failed`) seguem para `POST /api/v1/integracoes/n8n/whatsapp/eventos`, com ID da mensagem, status, telefone, timestamp, ID do número comercial e, quando presentes, código e descrição original da falha.
- Para falhas, o código é enviado como texto. A descrição é obtida de `error_data.details`, `message` ou `title`, nessa ordem, e limitada a 4.000 caracteres.
- Mensagens recebidas seguem para `POST /api/v1/integracoes/n8n/whatsapp/respostas`, com ID, telefone, timestamp e ID do número comercial.

O backend valida o `phoneNumberId` quando `WHATSAPP_PHONE_NUMBER_ID` está configurado, persiste os dados e associa o evento pelo ID da mensagem. Reentregas são deduplicadas pela API. As chamadas internas usam `X-Integracao-Token`; não há acesso direto do workflow ao PostgreSQL.

No caminho de sucesso, `Responder a Meta` devolve HTTP `200`. Os nós HTTP não têm uma rota explícita de recuperação para falha da API Java; nesses casos o nó de resposta pode não ser executado e a resposta externa fica sujeita ao comportamento padrão do n8n. Valide esse caso e a política de reentrega da Meta antes da produção.

O workflow verifica o token no GET de inscrição, mas não valida assinatura criptográfica dos POSTs recebidos. A API Java autentica a segunda etapa com `X-Integracao-Token`; isso não autentica diretamente a chamada pública da Meta ao n8n. Não use apenas a imprevisibilidade do caminho como proteção do webhook em produção.

## Importação e configuração

Antes de importar em outro ambiente, configure os itens abaixo. Os exports versionados usam valores ilustrativos e estão inativos para evitar execução acidental.

| Configuração | Onde aplicar |
| --- | --- |
| URL base HTTPS da API Java | Substituir `https://api.exemplo.invalid` nos nós HTTP Request; manter os caminhos `/api/v1/...`. |
| Token de integração | Substituir `SUBSTITUIR_TOKEN_INTEGRACAO` nos cabeçalhos `X-Integracao-Token` e usar o mesmo valor em `N8N_API_TOKEN` no Java. |
| HTTP Basic Auth | Os nós que chamam a API Java estão configurados com `httpBasicAuth`. Associe a credencial do ambiente se o proxy/túnel exigir Basic Auth; caso contrário, desative essa autenticação nesses nós e mantenha `X-Integracao-Token`. |
| Credencial da WhatsApp Cloud API | Associar ao nó de envio no primeiro workflow; o token do provedor não deve ser escrito no JSON. |
| ID do número comercial | Substituir `ID_NUMERO_COMERCIAL` na URL Graph e configurar o mesmo número em `WHATSAPP_PHONE_NUMBER_ID` no Java. |
| Caminho do webhook | Substituir `SUBSTITUIR_PATH_SECRETO` nos dois gatilhos do webhook e cadastrar a URL resultante na Meta. Use um valor exclusivo por ambiente. |
| Token de verificação | Substituir `SUBSTITUIR_TOKEN_VERIFICACAO` na condição do GET e cadastrar o mesmo valor na Meta. |
| Fuso horário | O Compose define `GENERIC_TIMEZONE` e `TZ` como `America/Sao_Paulo`; o agendamento depende dessa configuração global. |
| Versão do n8n | Definir uma tag fixa em `N8N_VERSION`. O exemplo está vazio e o Compose exige esse valor; confirme a versão homologada. |

Ao importar, associe as credenciais do ambiente às referências dos nós, confira a URL Graph e o template aprovado, valide a conectividade HTTPS e mantenha os workflows inativos durante a configuração. Só habilite o agendamento depois de confirmar autorização dos contatos, tratamento de falhas incertas, proteção do webhook e retenção dos dados.

## Verificações de homologação

O registro dos cenários, com a distinção entre ações reais e simuladas, está em [Homologação da Etapa 4](../../../docs/homologacao/etapa-4-relatorio.md). A revisão atual não executou workflows, testes automatizados, chamadas à Meta nem alterações na instância ou no banco.

- [Infraestrutura do n8n](../README.md)
- [Módulo de Consolidação](../../../docs/consolidacao/README.md)
- [Contrato OpenAPI](../../../docs/openapi.json)
