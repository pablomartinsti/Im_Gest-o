# IM Gestão

O IM Gestão é a API da Igreja Batista Imagine. A primeira versão reúne o acesso da equipe e o trabalho do Ministério de Consolidação, desde o recebimento de formulários até o primeiro contato por WhatsApp e a consulta de indicadores.

A versão publicada anteriormente no GitHub é **v0.1.0-rc.1**. A próxima imagem de homologação está configurada para **v0.1.0-rc.2**, sem alterar ou substituir a tag anterior. O `pom.xml` continua em **0.1.0-SNAPSHOT** para o desenvolvimento; as imagens de release recebem a versão da tag Git, não a versão Maven. A primeira entrega estável prevista será identificada como **1.0.0**. O contrato REST usa o prefixo **/api/v1**.

## Estrutura

O projeto é um monólito modular com uma aplicação Spring Boot, um projeto Maven e um banco PostgreSQL para a API. Usa Java 21, Spring Data JPA, Spring Security, JWT, Flyway, Docker e Maven Wrapper. Os testes de integração usam PostgreSQL com Testcontainers.

| Caminho | Responsabilidade |
| --- | --- |
| `src/main/java/br/com/igrejabatistaimagem` | Classe principal `ImGestaoApplication`, configurações globais e tratamento de exceções |
| `src/main/java/br/com/igrejabatistaimagem/usuarios` | Autenticação, usuários e permissões |
| `src/main/java/br/com/igrejabatistaimagem/consolidacao` | Formulários, contatos, atendimentos, relatórios e integração WhatsApp |
| `src/main/resources/db/migration` | Histórico de alterações no banco |
| `src/test/java/br/com/igrejabatistaimagem` | Testes dos módulos e da aplicação |
| `integracoes/n8n` | Infraestrutura independente e automações da consolidação |

Novos módulos podem ser acrescentados à medida que a igreja definir suas necessidades.

### Versões do projeto

| Componente | Versão/configuração no repositório |
| --- | --- |
| Java | 21 |
| Spring Boot | 4.2.0, definido no `pom.xml` |
| Maven | Wrapper 3.3.4, distribuição Maven 3.10.2 |
| PostgreSQL | 17.12 nos dois arquivos Compose |
| Bibliotecas com versão explícita | libphonenumber 9.0.44, Apache POI 6.0.0 e JaCoCo 0.8.14; versões Spring/Flyway são gerenciadas pelo Spring Boot |
| n8n | `N8N_VERSION` é obrigatório no Compose, mas está vazio em `integracoes/n8n/.env.example`; a versão efetivamente homologada precisa ser confirmada e fixada antes de provisionar outra instância |

## Pré-requisitos

- JDK 21 selecionado no VS Code ou terminal.
- Docker com Compose v2 para o PostgreSQL local, as execuções com Compose e os testes de integração.
- Maven Wrapper já incluído no projeto.

## Variáveis de ambiente

Copie [`.env.example`](.env.example) para `.env` em instalações novas. Para um volume existente, preserve o arquivo real e confira [como continuar com o banco anterior](#banco-existente-e-migração).

| Variável | Uso |
| --- | --- |
| `POSTGRES_DB` | Banco da aplicação. Padrão `im_gestao` |
| `POSTGRES_USER`, `POSTGRES_PASSWORD` | Credenciais do PostgreSQL |
| `POSTGRES_PORT` | Porta no computador. Padrão `5434`. A porta interna do PostgreSQL é `5432` |
| `SERVER_PORT` | Porta da API. Padrão `8083`, tanto no Java local quanto no Compose de produção |
| `DB_URL` | Sobrescreve a URL JDBC ao rodar Java diretamente. O Compose de produção já usa o serviço `postgres` e `POSTGRES_DB` |
| `JWT_SECRET_BASE64` | Chave permanente em Base64 com pelo menos 32 bytes. Preserve a chave existente na atualização |
| `ADMIN_EMAIL`, `ADMIN_PASSWORD` | Credenciais exigidas na inicialização quando ainda não há uma conta ADMIN. A senha tem no mínimo 8 caracteres e até 72 bytes UTF-8. Depois do primeiro login, retire os valores do ambiente |
| `CORS_ORIGINS` | URLs completas do front-end separadas por vírgula e sem barra final. Padrão local `http://localhost:4200` |
| `N8N_API_TOKEN` | Credencial `X-Integracao-Token` entre n8n e Java. Valor vazio bloqueia essas rotas |
| `WHATSAPP_PHONE_NUMBER_ID` | Identificador do número comercial na Meta. Quando configurado, é exigido nos callbacks de eventos e respostas |
| `IM_GESTAO_IMAGE` | Imagem GHCR versionada usada pelo Compose de homologação/produção; exemplo no `.env.example` |
| `API_MEMORY_LIMIT` | Limite de memória do container Java; padrão `512m` no Compose de produção |
| `JAVA_TOOL_OPTIONS` | Opções da JVM; padrão `-Xmx256m` no Compose de produção |
| `POSTGRES_MEMORY_LIMIT` | Limite de memória do PostgreSQL da aplicação; padrão `256m` no Compose de produção |

Em desenvolvimento, a chave JWT vazia gera uma chave efêmera. O Compose de produção exige chave permanente, token de integração, ID do número e origens CORS. O emissor JWT continua `im-consolidacao` para preservar a compatibilidade com tokens já emitidos; não houve troca nesta refatoração. Com a mesma chave, a mesma conta ativa e a mesma versão de token, tokens ainda válidos seguem aceitos até a expiração.

## Autenticação e permissões

- **ADMIN** é uma conta única, provisionada na inicialização. Gerencia contas SECRETARIA e USUARIO, opera a Consolidação e consulta relatórios. Pode trocar a própria senha pela API.
- **SECRETARIA** opera a Consolidação, consulta relatórios e pode listar e consultar todas as contas. Pode cadastrar, ativar e desativar contas SECRETARIA e USUARIO.
- **USUARIO** pode consultar o próprio perfil e trocar a própria senha após o login.

As operações públicas são o login em `POST /api/v1/auth/login`, a submissão em `POST /api/v1/formularios` e a consulta de origens ativas em `GET /api/v1/formularios/origens`. As rotas de gestão exigem JWT e a integração n8n usa exclusivamente `X-Integracao-Token`. Consulte a [matriz de permissões](docs/usuarios/README.md#fluxo-e-regras-de-acesso) e o [procedimento de recuperação do ADMIN](docs/usuarios/README.md#recuperação-do-admin).

## Executar localmente

Na raiz do projeto, inicie o PostgreSQL com `docker compose up -d postgres`. Depois execute `ImGestaoApplication` no VS Code com o JDK 21. Também é possível iniciar com `.\mvnw.cmd spring-boot:run` no PowerShell ou `./mvnw spring-boot:run` no Linux. A API local usa `http://127.0.0.1:8083`.

## Executar a suíte de testes

Os testes usam o Docker com Testcontainers e um PostgreSQL isolado. Com o JDK 21 selecionado, execute na raiz do projeto:

- Windows PowerShell: `.\mvnw.cmd clean verify`
- Linux: `./mvnw clean verify`

O Maven descobre os testes JUnit com sufixo `Tests` e o teste de contexto da aplicação. Os testes de integração também rodam no `verify` via Surefire e Testcontainers; exigem Docker disponível. Após a execução, consulte o relatório JaCoCo em `target/site/jacoco/index.html`. O projeto mede a cobertura, sem impor um limite de aprovação nesta etapa.

A suíte cobre autenticação e autorização, formulários, importação, atendimentos, WhatsApp, relatórios e persistência PostgreSQL. Os artefatos da última execução ficam em `target/surefire-reports` e `target/site/jacoco`; confira suas datas antes de usá-los como evidência de uma validação atual.

O último resultado automatizado informado para o projeto foi **138 testes, 0 falhas, 0 erros, 0 ignorados e BUILD SUCCESS**. Esse resultado foi fornecido pelo responsável e não foi reexecutado nesta revisão documental. O relatório da Etapa 3 preserva o resultado histórico daquela etapa (117 testes).

## Docker em homologação e produção

Combine [`compose.yaml`](compose.yaml) e [`compose.prod.yaml`](compose.prod.yaml). O projeto `im-gestao` sobe a API e o PostgreSQL da aplicação. O Compose de produção usa uma imagem pronta do GHCR e não compila Java na VPS. O volume padrão é `im-gestao_postgres_dados`. O [n8n](integracoes/n8n/README.md) usa outro projeto e seu próprio banco.

```bash
cp .env.example .env
# Edite .env com credenciais fortes e a tag de imagem aprovada.
docker compose -f compose.yaml -f compose.prod.yaml config --quiet
docker compose -f compose.yaml -f compose.prod.yaml pull api
docker compose -f compose.yaml -f compose.prod.yaml up -d
```

O GHCR é privado: autentique o usuário da VPS no `ghcr.io` com um token autorizado a ler o pacote antes do `pull`. Não grave o token no `.env` nem no repositório. Os limites iniciais de homologação são `API_MEMORY_LIMIT=512m`, `JAVA_TOOL_OPTIONS=-Xmx256m` e `POSTGRES_MEMORY_LIMIT=256m`; ajuste-os por ambiente e valide o consumo real na VPS antes de ampliar o uso.

Para desenvolvimento, o Dockerfile continua compilando o projeto localmente: `docker build -t im-gestao:local .`. O fluxo normal de desenvolvimento também pode iniciar o PostgreSQL pelo Compose e executar a aplicação com Maven/VS Code, conforme [Executar localmente](#executar-localmente).

Em uma VPS, encaminhe o proxy HTTPS do host para `127.0.0.1:8083`. O PostgreSQL também fica no loopback do host. Configure as origens CORS e os limites de requisições no proxy para o formulário público e o login. Informe claramente no formulário que o envio solicita acompanhamento pelo WhatsApp e registra a autorização obtida na coleta. Antes de ligar o disparo automático para um formulário aberto, avalie a triagem ou proteção antispam da igreja. Se usar ngrok no desenvolvimento, alinhe a porta do túnel com a do Java.

### Versionamento e publicação da imagem

O workflow preserva a CI existente (`clean verify`) em pushes de branches, pull requests e execuções manuais. Em uma tag `v*`, ele executa os mesmos testes e somente publica a imagem se o job de testes terminar com sucesso. A imagem `ghcr.io/pablomartinsti/im-gestao` recebe a tag Git (por exemplo, `v0.1.0-rc.2`) e uma tag de commit `sha-...`; `latest` não é publicada.

O `.env.example` aponta para a próxima versão de homologação, `v0.1.0-rc.2`. Após a aprovação e integração desta configuração, crie e publique essa nova tag para disparar o workflow; ele executa os testes e só então publica a imagem. A tag anterior `v0.1.0-rc.1` permanece intacta e não será reutilizada. Para versões futuras, crie tags SemVer novas e únicas (`vMAJOR.MINOR.PATCH` ou `vMAJOR.MINOR.PATCH-rc.N`); nunca reutilize nem mova tags publicadas.

```bash
git tag -a v0.1.0-rc.2 -m "Release v0.1.0-rc.2"
git push origin v0.1.0-rc.2
```

Mantenha o pacote GHCR privado e confira as permissões de leitura para a conta/token usado na VPS. Se o GitHub não associar automaticamente o pacote privado ao repositório privado, configure a associação e o acesso do repositório nas configurações do pacote. A publicação não instala nem atualiza serviços na VPS: primeiro valide a imagem e os limites em homologação. Consulte o [registro da Etapa 6](docs/homologacao/etapa-6-relatorio.md).

## Banco existente e migração

A V13 passou a aceitar o perfil `USUARIO`. A migration `V14__garantir_admin_unico.sql` cria um índice único parcial para o perfil `ADMIN`, inclusive quando a conta está inativa. Se o banco já tiver mais de um ADMIN, o Flyway interrompe a atualização e sinaliza a inconsistência. Use o [procedimento para cadastros legados](docs/usuarios/README.md#se-a-v14-encontrar-múltiplos-administradores) para preservar as contas e resolver a duplicidade.

O ambiente anterior foi identificado como projeto `im-consolidacao`, serviço `postgres`, banco `im_consolidacao` e volume `im-consolidacao_postgres_dados`. O histórico do Flyway chegava à V12 nesse ambiente. Antes da mudança, confirme esses nomes e a porta na máquina correspondente. A mudança de nome do projeto Compose aponta para outro volume por padrão. Em um volume já inicializado, alterar `POSTGRES_DB` ou as credenciais no `.env` por si só não renomeia o banco nem altera usuários. [Nome de projeto no Docker Compose](https://docs.docker.com/compose/how-tos/project-name/).

### Continuar com o banco anterior

Para usar o PostgreSQL atual com o Java no VS Code, configure `POSTGRES_DB=im_consolidacao` no `.env` e preserve usuário, senha, porta e chave JWT. Se precisar operar a instalação antiga pelo Compose a partir desta pasta, também selecione `COMPOSE_PROJECT_NAME=im-consolidacao` ou passe `-p im-consolidacao` no comando. Assim o Docker encontra os recursos do projeto antigo. Retire essa substituição quando for usar o novo projeto e confira se `DB_URL` não aponta para o banco anterior.

### Migrar para im_gestao em uma janela aprovada

Execute o roteiro apenas depois da revisão do responsável. Mantenha o volume original disponível até a conferência e programe a pausa das escritas na origem para o backup usado na troca definitiva, incluindo as automações.

1. Em um terminal Bash na raiz do projeto, confirme o banco de origem e gere um backup em formato próprio do PostgreSQL com o script [`scripts/backup.sh`](scripts/backup.sh). Preserve as credenciais originais no `.env` desse ambiente.

   ```bash
   docker compose -p im-consolidacao ps
   docker compose -p im-consolidacao exec -T postgres sh -c \
     'psql -X -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d im_consolidacao -c "SELECT current_database();"'
   COMPOSE_PROJECT_NAME=im-consolidacao POSTGRES_DB=im_consolidacao bash scripts/backup.sh
   ```

2. Prepare separadamente o destino `im-gestao` com `POSTGRES_DB=im_gestao` e um volume novo. Use uma porta livre durante a conferência, por exemplo `5435` se a origem usa `5434`. Suba apenas o PostgreSQL de destino. Confira, antes de restaurar, que o destino é o banco novo e que o schema da aplicação ainda está vazio.

   ```bash
   export POSTGRES_PORT=5435
   export POSTGRES_DB=im_gestao
   docker compose -p im-gestao up -d postgres
   docker compose -p im-gestao exec -T postgres sh -c \
     'psql -X -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB" -c "SELECT current_database();" -c "SELECT tablename FROM pg_tables WHERE schemaname = '\''public'\'' ORDER BY tablename;"'
   ```

3. Substitua o caminho em `dump` pelo arquivo gerado e confirme que `pg_restore --list` mostra as tabelas da aplicação e `flyway_schema_history`. Restaure no destino em uma transação. O usuário do destino será o proprietário dos objetos criados. Se houver grants personalizados no ambiente de origem, revise-os separadamente. [pg_dump](https://www.postgresql.org/docs/17/app-pgdump.html) · [pg_restore](https://www.postgresql.org/docs/17/app-pgrestore.html).

   ```bash
   dump='backups/arquivo-gerado.dump'
   docker compose -p im-gestao exec -T postgres pg_restore --list < "$dump"
   docker compose -p im-gestao exec -T postgres sh -c \
     'exec pg_restore --single-transaction --no-owner --no-privileges -U "$POSTGRES_USER" -d "$POSTGRES_DB"' < "$dump"
   ```

4. Compare na origem e no destino as contagens das tabelas e o histórico `SELECT version, checksum, success FROM flyway_schema_history ORDER BY installed_rank;`. Depois aponte a API para `im_gestao`, com a chave JWT e as credenciais de integração existentes. Confirme a inicialização do Flyway, o login, as rotas usadas pelo front-end e a integração antes de liberar as escritas. Durante a validação, o projeto e o volume antigos ficam disponíveis. Se já houver novas escritas no destino, concilie os registros antes de voltar para a origem.

## Documentação

- [Situação das etapas e homologação da Etapa 4](docs/homologacao/etapa-4-relatorio.md)
- [Usuários e autenticação](docs/usuarios/README.md)
- [Consolidação](docs/consolidacao/README.md)
- [Integrações n8n](integracoes/n8n/README.md)
- [Especificação OpenAPI](docs/openapi.json)
- [Relatório de homologação da Etapa 3](docs/homologacao/etapa-3-relatorio.md)

O contrato OpenAPI pode ser importado no Postman. Não há uma coleção Postman dedicada no workspace; ela foi removida anteriormente e não foi recriada nesta etapa.

## Situação das etapas

| Etapa | Situação |
| --- | --- |
| 1 — Usuários e segurança | Concluída no escopo homologado |
| 2 — Regras de consolidação | Concluída |
| 3 — Homologação e documentação da API | Concluída |
| 4 — Integração n8n e WhatsApp | Homologação funcional concluída |
| 5 — GitHub e CI | CI existente; publicação condicional da imagem preparada, validação no GitHub pendente |
| 6 — Preparação da implantação | Configuração de imagem e documentação preparadas; publicação/homologação na VPS aguardam aprovação |
| 7 — Homologação final da V1 | Pendente, após implantação na VPS |

A homologação funcional da Etapa 4 não equivale à validação em produção. Antes da VPS, ainda é necessário fixar a versão do n8n, revisar a segurança do webhook externo, provisionar e proteger segredos, validar proxy/TLS, firewall, backups/restauração, limites do formulário público e operação dos workflows. Consulte o [relatório da Etapa 4](docs/homologacao/etapa-4-relatorio.md).

