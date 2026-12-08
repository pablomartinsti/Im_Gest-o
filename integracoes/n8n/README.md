# n8n no IM Gestão

O n8n encaminha eventos do WhatsApp à API Java e pode solicitar o primeiro disparo. A integração usa HTTPS e o cabeçalho `X-Integracao-Token`. O n8n usa seu próprio PostgreSQL para guardar suas configurações. Os dados do IM Gestão são acessados pela API.

- [Ambientes](#ambientes)
- [Nova instância](#nova-instância)
- [Operação e segurança](#operação-e-segurança)
- [Automações](#automações)

## Ambientes

| Ambiente | Instância do n8n |
| --- | --- |
| Desenvolvimento | Instância existente, com acesso à URL HTTPS de teste da API |
| Homologação | Instância existente na VPS do desenvolvedor |
| Produção | Instância independente na futura VPS da igreja |

O Compose da raiz do IM Gestão sobe apenas os serviços da aplicação. O Compose desta pasta usa o projeto `imagine-n8n`, a porta `127.0.0.1:5678` e os volumes `postgres_n8n_dados` e `n8n_dados`. O banco do n8n é acessível na rede interna do Compose. Use esta configuração para provisionar uma instância nova.

## Nova instância

1. Na pasta `integracoes/n8n`, copie `.env.example` para `.env`. Preencha as variáveis do quadro.
2. Configure o proxy reverso com TLS para encaminhar o domínio a `127.0.0.1:5678`. O Compose define um salto de proxy. Confira o número de saltos e os cabeçalhos encaminhados conforme a topologia da instalação. [URLs de webhook atrás de um proxy](https://docs.n8n.io/hosting/configuration/configuration-examples/webhook-url/).
3. Na instalação futura, valide as variáveis com `docker compose config --quiet` e execute `docker compose up -d` para subir esta instância. Crie o administrador no editor e siga o guia de importação do módulo.

| Variável | Uso |
| --- | --- |
| `N8N_VERSION` | Tag obrigatória e fixa da imagem. O exemplo está vazio e o Compose não inicia sem ela. Confirme a versão usada na homologação antes de escolher a tag. Este Compose usa `N8N_WEBHOOK_URL`, disponível a partir do n8n 2.30.0; instalações anteriores usam `WEBHOOK_URL`. |
| `N8N_DB_USER` e `N8N_DB_PASSWORD` | Credenciais próprias do PostgreSQL do n8n. |
| `N8N_HOST` | Nome público do host, sem esquema, porta ou barra. |
| `N8N_ENCRYPTION_KEY` | Chave permanente de criptografia. Guarde uma cópia protegida junto com o plano de restauração. |
| `GENERIC_TIMEZONE` e `TZ` | Definidos no Compose como `America/Sao_Paulo`; o fuso é global para os workflows. |

## Operação e segurança

- Guarde o `.env`, os backups e as cópias operacionais dos workflows em local restrito. Preserve a chave de criptografia ao restaurar as credenciais do n8n em outra instância.
- Configure os segredos do Java e do provedor nas credenciais ou referências seguras do próprio n8n. Os exports versionados de [Consolidação](consolidacao/README.md) estão inativos e usam marcadores que precisam ser substituídos; não os ative sem concluir a configuração. Revise cabeçalhos, caminhos de callback e dados fixados antes de compartilhar novas exportações. [Importação e exportação no n8n](https://docs.n8n.io/workflows/export-import/).
- Faça backup do banco e do volume do n8n de forma independente do IM Gestão. O Compose desta pasta guarda dados de falhas e habilita limpeza das execuções com idade máxima de 168 horas. O payload bruto pode conter dados pessoais. Restrinja o acesso a esses registros.
- O token da API Java protege a comunicação entre o n8n e o IM Gestão. O workflow de webhook verifica o token apenas no GET de validação; o POST não valida assinatura da Meta. Antes de produção, confirme a proteção externa do callback e não dependa de um caminho secreto como única defesa.

## Automações

- [Consolidação e WhatsApp](consolidacao/README.md)
- [Documentação do IM Gestão](../../README.md)
