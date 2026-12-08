# Encerramento da homologação funcional — Etapa 4/7

**Aplicação:** IM Gestão — API Java, n8n e WhatsApp Cloud API  
**Situação:** homologação funcional concluída; implantação e homologação de produção pendentes.

## Escopo e evidência

Este registro consolida os cenários informados pelo responsável do projeto e a revisão dos workflows exportados, documentação, contratos Java, migrations e testes existentes. Os cenários não foram repetidos nesta revisão. Nenhum teste automatizado, chamada à API/Meta, execução de workflow ou operação no banco foi realizada.

O n8n comunica-se com a API Java por HTTP e usa PostgreSQL próprio para seus dados operacionais. A API Java usa outro PostgreSQL e o Flyway; os workflows não acessam diretamente o banco do IM Gestão.

## Cenários reportados

| Cenário | Resultado reportado | Natureza conforme evidência fornecida |
| --- | --- | --- |
| Cadastro pelo formulário público; criação do contato e atendimento | Validado | Modo de execução não especificado |
| Reserva do primeiro disparo | Validado | Modo de execução não especificado |
| Envio do template `consolidacao_primeiro_contato` em `pt_BR` | Envio real validado | Real |
| Confirmação de envio, entrega, leitura e resposta | Validada | Integração real reportada |
| Bloqueio de disparos duplicados | Validado | Modo de execução não especificado |
| Falha de parâmetro inválido `131009` | Validada | Modo real/simulado não especificado |
| Mensagem não entregue `131026` | Validada | Modo real/simulado não especificado |
| Falha de pagamento `131042` | Validada | Modo real/simulado não especificado |
| Restrição da conta Meta `131031` | Validada | Modo real/simulado não especificado |
| Falha temporária `131016` e falha desconhecida | Validadas | Modo real/simulado não especificado |
| Solicitação manual de nova tentativa elegível e bloqueio das não autorizadas | Validados | Modo de execução não especificado; a solicitação não envia automaticamente |
| Resultado HTTP incerto `504` e falha de conexão do HTTP Request | Validados | Tipo de simulação/injeção não especificado |
| Reserva mantida em processamento diante de resultado incerto | Validada | Modo de execução não especificado |
| Recebimento de falha real pelo webhook | Validado | Real |
| Persistência da descrição original da falha | Validada por simulação, conforme informado | Simulado |
| Processamento de múltiplos contatos em uma execução e encerramento com fila vazia | Validados | Modo de execução não especificado |
| Execução automática pelo Schedule Trigger | Validada com agendamento temporário e fila vazia | Execução real do workflow; sem envio externo nessa execução |
| Limpeza dos dados fictícios de homologação | Reportada como concluída | Não conferida nesta revisão |

Quando o modo de execução não foi indicado, o relatório não atribui o cenário a uma chamada real da Meta nem a uma simulação. A validação real do envio e dos eventos não transforma os cenários de falha em testes reais do provedor.

## Resultado automatizado informado

Último resultado confirmado pelo responsável: **138 testes executados, 0 falhas, 0 erros, 0 testes ignorados e `BUILD SUCCESS`**. O resultado foi informado pelo usuário e não foi reproduzido nesta revisão.

O relatório histórico da Etapa 3 registra 117 testes para aquela execução anterior. Os números correspondem a momentos distintos; o registro antigo foi mantido como histórico.

## Implementação documentada

- O workflow de primeiro disparo reserva individualmente pela API, usa nome e telefone dinâmicos no template, registra aceite ou falha confirmada e busca a próxima reserva. Falhas incertas interrompem a execução, mantendo a reserva em `EM_ENVIO`; não há repetição automática da mesma mensagem.
- O webhook GET verifica `hub.mode` e o token de verificação e devolve `hub.challenge`. O POST extrai status e mensagens recebidas, encaminha os eventos à API e captura a descrição original da falha, limitada a 4.000 caracteres.
- O endpoint Java de resultado do primeiro disparo aceita descrição original opcional de até 2.000 caracteres; o endpoint de eventos aceita descrição opcional de até 4.000 caracteres. O código e a descrição Meta são persistidos internamente. A API deduplica eventos e resultados conforme as regras existentes.
- `docs/openapi.json` descreve os contratos acima e pode ser importado no Postman. Não há coleção Postman dedicada no workspace; ela foi removida anteriormente.

## Inconsistências e riscos a avaliar

1. **Autenticidade do webhook externo:** o GET valida o desafio da Meta, mas o workflow não valida assinatura criptográfica dos POSTs. O token `X-Integracao-Token` protege a chamada do n8n à API Java, não a chamada pública da Meta ao n8n. Antes da VPS, validar um mecanismo de autenticação dos POSTs; não depender exclusivamente do caminho secreto.
2. **Credenciais nos exports:** os JSONs locais tinham token de integração, token de verificação, caminho de webhook e endereço do túnel do ambiente. Os exports versionados foram sanitizados com marcadores, configurados como inativos e tiveram somente esses valores de ambiente substituídos; a lógica dos nós foi preservada. A instância n8n em execução e suas credenciais não foram alteradas. Se os valores antigos também estiverem em uso e tiverem sido compartilhados, rotacione-os de forma coordenada no Java, n8n e provedor.
3. **Versão do n8n:** `N8N_VERSION` é obrigatória no Compose, mas está vazia em `.env.example`. A versão efetivamente usada na homologação precisa ser confirmada e fixada antes de provisionar outra instância.
4. **Persistência da categoria:** a constraint da migration V15 aceita `DESTINATARIO`, `INTEGRACAO` e `DESCONHECIDA`; categorias `TEMPLATE` e `CONFIGURACAO` são persistidas como `INTEGRACAO`, enquanto o motivo e a orientação apresentados pela API são derivados do código. A ressalva já consta no relatório da Etapa 3 e permanece sem alteração de schema.
5. **Coleção Postman:** não existe coleção dedicada no workspace. O OpenAPI pode ser importado; criar ou republicar uma coleção fica para aprovação futura.
6. **Estado do Git/CI:** a pasta atual não contém metadados `.git`; não foi possível verificar arquivos staged/rastreados, histórico ou configuração remota. O workflow `.github/workflows/ci.yaml` já define `clean verify` para push, pull request e execução manual, mas não foi possível validar uma execução no GitHub. Os scripts auxiliares em `.github/modernize/java-upgrade` têm um `.gitignore` local abrangente e não são necessários à aplicação; mantenha-os fora do versionamento salvo decisão explícita.

## Preparação para VPS e GitHub

Antes do primeiro envio ao GitHub:

- Inicializar/revisar o repositório e inspecionar `git status`, arquivos staged e histórico antes de qualquer commit.
- Validar no GitHub o workflow `.github/workflows/ci.yaml`, incluindo execução em pull request e disponibilidade do Docker/Testcontainers. O arquivo está presente, mas a integração com um repositório remoto ainda não foi verificada.
- Confirmar que `.env` e `.env.*` reais não estão versionados. O `.gitignore` cobre variáveis de ambiente, `target/`, logs, dumps, backups e chaves; há um `.env` local e uma pasta `target/`, ambos não foram lidos/alterados nesta revisão. Não foram encontrados logs, arquivos temporários ou backups no inventário. O `.env` de `integracoes/n8n` não existe; mantenha apenas o `.env.example`.
- Os arquivos auxiliares em `.github/modernize/java-upgrade` são protegidos por um `.gitignore` local; não foram encontrados registros de sessão gerados. Não os inclua no Git sem decisão explícita.
- Executar um scanner de segredos e revisar dados pessoais, URLs de ambiente, credenciais e caminhos de webhook em todos os arquivos. Os exports sanitizados não contêm dados fixados de execução.
- Confirmar a tag do n8n, preencher os `.env` locais com valores próprios e manter tokens, chaves e credenciais fora dos exports e do Git.
- Revisar o webhook POST, o proxy/TLS, os cabeçalhos encaminhados e o número de saltos configurados no n8n.
- Na VPS, limitar PostgreSQL e API ao loopback/rede privada; validar firewall, acesso SSH, proxy HTTPS, portas expostas e CORS.
- Provisionar `JWT_SECRET_BASE64`, `N8N_API_TOKEN`, `WHATSAPP_PHONE_NUMBER_ID`, credenciais PostgreSQL, chave de criptografia do n8n e credenciais do provedor em armazenamento protegido. Confirmar estratégia de rotação e backup da chave do n8n.
- Validar backups e restauração dos dois bancos, retenção dos payloads do n8n, limites de requisição no formulário/login e proteção antispam antes de abrir o formulário.
- Confirmar template aprovado, autorização dos destinatários, URL e verificação do webhook, políticas de reentrega e tratamento de eventos antes de ativar os workflows.
- Concluir CI na Etapa 5, implantação/CD na Etapa 6 e executar a homologação final na VPS na Etapa 7.

## Progresso do projeto

| Etapa | Situação |
| --- | --- |
| 1 — Usuários e segurança | Concluída no escopo homologado |
| 2 — Regras de consolidação | Concluída |
| 3 — Homologação e documentação da API | Concluída |
| 4 — Integração n8n e WhatsApp | Homologação funcional concluída |
| 5 — GitHub e CI | Próxima etapa; workflow definido, validação no GitHub pendente |
| 6 — Implantação na VPS e CD | Pendente |
| 7 — Homologação final da V1 | Pendente |

**Não considerar o sistema homologado em produção.** A Etapa 4 confirma a homologação funcional relatada; segurança, configuração de infraestrutura, implantação e validação na VPS ainda estão pendentes.
