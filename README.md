
# IM Gestão — Backend Java

API REST desenvolvida para a Igreja Batista Imagine, com foco na consolidação de contatos, gestão de atendimentos, automação de processos e geração de relatórios.

O projeto busca centralizar informações, organizar o acompanhamento de pessoas e automatizar o primeiro contato por meio da integração com o WhatsApp.

**Status:** Em desenvolvimento.

## Tecnologias

- Java 21
- Spring Boot
- Spring Security
- Spring Data JPA
- PostgreSQL
- Flyway
- JWT
- Maven
- Docker e Docker Compose
- n8n
- WhatsApp Cloud API
- Testcontainers
- JaCoCo

## Principais funcionalidades

- Autenticação JWT e controle de acesso por perfis.
- Gerenciamento de usuários.
- Recebimento e consolidação de formulários.
- Importação de formulários por planilhas Excel.
- Gerenciamento de contatos e atendimentos.
- Controle de status dos atendimentos.
- Automação do primeiro contato via WhatsApp.
- Processamento de eventos de envio, entrega, leitura e resposta.
- Prevenção de processamento duplicado de eventos.
- Geração de relatórios de pessoas, formulários e atendimentos.

## Arquitetura

A aplicação possui organização modular, separando os domínios de usuários e consolidação, com persistência relacional e integração com serviços externos.

```mermaid
flowchart TD
    A[Frontend] -->|HTTP REST| B[API Java - Spring Boot]
    B --> C[PostgreSQL]
    D[n8n] <-->|HTTP REST| B
    D <-->|Mensagens e eventos| E[WhatsApp Cloud API]
```

## Diferenciais técnicos

- API REST versionada em `/api/v1`, com 36 operações documentadas.
- Migrations de banco de dados com Flyway.
- Validação de dados e regras de negócio.
- Integração com serviços externos.
- Testes automatizados com PostgreSQL isolado via Testcontainers.
- Cobertura de testes com JaCoCo.
- Infraestrutura baseada em containers Docker.

## Estrutura do projeto

- `src/main/java` — Código-fonte da aplicação.
- `src/main/resources/db/migration` — Migrations do banco de dados.
- `src/test/java` — Testes automatizados.
- `docs` — Documentação técnica.
- `integracoes/n8n` — Workflows e configuração das integrações.
- `scripts` — Scripts de manutenção e backup.

## Executando localmente

### Pré-requisitos

- JDK 21
- Docker
- Docker Compose v2

Crie um arquivo `.env` a partir do `.env.example` e configure as variáveis de ambiente necessárias.

### Windows

```powershell
docker compose up -d postgres
.\mvnw.cmd spring-boot:run
```

### Linux

```bash
docker compose up -d postgres
./mvnw spring-boot:run
```

API local:

```text
http://127.0.0.1:8083
```

## Testes automatizados

Windows:

```powershell
.\mvnw.cmd clean verify
```

Linux:

```bash
./mvnw clean verify
```

Relatórios:

- Testes: `target/surefire-reports`
- Cobertura: `target/site/jacoco/index.html`

## Documentação técnica

- [Contrato OpenAPI](docs/openapi.json)
- [Integrações n8n e WhatsApp](docs/integracoes.md)
- [Infraestrutura e deploy](docs/deploy.md)

## Segurança e operação

As credenciais e os tokens são configurados por variáveis de ambiente e não devem ser versionados.

A validação da assinatura dos webhooks públicos da Meta permanece como ponto de revisão antes da exposição em produção.

## Desenvolvimento

Projeto desenvolvido em colaboração com outro desenvolvedor responsável pelo Frontend.

Atuo na condução do Backend com auxílio de inteligência artificial, participando da definição de requisitos, regras de negócio, validação de funcionalidades, documentação, integrações e implantação.

## Autor

Pablo Ferreira Martins

Estudante de Engenharia de Software | Desenvolvimento Backend

[LinkedIn](https://www.linkedin.com/in/pablo-ferreira-martins/) |
[GitHub](https://github.com/pablomartinsti)
