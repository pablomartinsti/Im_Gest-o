# Integrações n8n e WhatsApp

O n8n encaminha eventos da WhatsApp Cloud API à API Java e pode reservar o primeiro disparo de atendimentos elegíveis. A integração usa HTTPS e o cabeçalho `X-Integracao-Token`.

O n8n usa PostgreSQL próprio. A API Java acessa o banco da aplicação somente por seus serviços e não recebe o banco do n8n.

## Contratos da API

- `POST /api/v1/integracoes/n8n/primeiro-disparo/reservas`
- `PUT /api/v1/integracoes/n8n/primeiro-disparo/reservas/{reservaId}/resultado`
- `POST /api/v1/integracoes/n8n/whatsapp/eventos`
- `POST /api/v1/integracoes/n8n/whatsapp/respostas`

O contrato completo está em [openapi.json](openapi.json).

## Primeiro disparo

O workflow `IM - 01 - Primeiro Disparo.json` possui execução manual e agendamento de segunda a sexta às 09h no fuso global `America/Sao_Paulo`.

1. Reserva o próximo atendimento elegível.
2. Envia o template aprovado pela WhatsApp Cloud API.
3. Registra o ID de mensagem após aceite ou registra uma falha confirmada.
4. Interrompe em resultado incerto, mantendo a reserva em processamento até conciliação.
5. Não repete o envio após falha ou resultado confirmado.

Os arquivos ficam em `integracoes/n8n/consolidacao/`.

## Webhook da Meta

O workflow `IM - 02 - Webhook WhatsApp.json` atende à inscrição GET e aos eventos POST da Meta.

Os eventos reconhecidos são envio, entrega, leitura, falha e resposta. Reentregas são deduplicadas pela API. A API valida `phoneNumberId` quando `WHATSAPP_PHONE_NUMBER_ID` está configurado.

Eventos públicos do webhook não são autenticados pela assinatura da Meta pelo n8n. Proteja o endpoint externamente por HTTPS e confirme a política de reentrega da Meta antes da produção.

## Configuração

Antes de importar os workflows:

1. Copie `integracoes/n8n/.env.example` para `integracoes/n8n/.env`.
2. Defina uma tag fixa para `N8N_VERSION`.
3. Configure `N8N_DB_USER`, `N8N_DB_PASSWORD`, `N8N_HOST` e `N8N_ENCRYPTION_KEY`.
4. Substitua a URL ilustrativa `https://api.exemplo.invalid` pelas URLs reais da API.
5. Use o mesmo valor de `N8N_API_TOKEN` no Java e no cabeçalho `X-Integracao-Token`.
6. Configure a credencial da WhatsApp Cloud API sem gravar o token no export.
7. Configure o ID do número comercial na Meta e em `WHATSAPP_PHONE_NUMBER_ID`.
8. Defina um caminho exclusivo e um token de verificação para o webhook.
9. Mantenha os workflows inativos até revisar URLs, credenciais e autorização dos contatos.

## n8n local ou VPS

O Compose do n8n usa `integracoes/n8n/compose.yaml`, o projeto `imagine-n8n` e o banco exclusivo `n8n`.

```bash
cd integracoes/n8n
docker compose config --quiet
docker compose up -d
```

Os serviços ficam publicados em loopback:

- n8n: `127.0.0.1:5678`
- PostgreSQL do n8n: rede interna do Compose

Exponha o editor e os webhooks somente por HTTPS e proxy reverso protegido.

## Segurança e operação

- Guarde `.env`, a chave de criptografia e os backups do n8n em local restrito.
- Preserve `N8N_ENCRYPTION_KEY` ao restaurar credenciais.
- Faça backup independente do PostgreSQL do n8n e do volume do IM Gestão.
- O histórico de execução não deve armazenar dados pessoais desnecessários.
- Não autentique o webhook público apenas pela imprevisibilidade do caminho.
- Não abra diretamente o PostgreSQL do n8n ou da aplicação para a internet.
- Não existe nova tentativa pública após falha confirmada, início manual ou finalização.
