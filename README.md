# IM Gestão

API da Igreja Batista Imagine para autenticação da equipe, consolidação de formulários, atendimentos e relatórios.

A aplicação usa Java 21, Spring Boot, Spring Security com JWT, Spring Data JPA, PostgreSQL, Flyway e Docker Compose. O contrato REST usa `/api/v1` e contém 36 operações.

## Documentação

- [Contrato da API](docs/openapi.json)
- [Integrações n8n e WhatsApp](docs/integracoes.md)
- [Infraestrutura e deploy](docs/deploy.md)

## Estrutura

- `src/main/java/br/com/igrejabatistaimagem/usuarios` - autenticação e usuários
- `src/main/java/br/com/igrejabatistaimagem/consolidacao` - formulários, contatos, atendimentos e relatórios
- `src/main/resources/db/migration` - migrations do banco
- `src/test/java/br/com/igrejabatistaimagem` - testes automatizados
- `integracoes/n8n` - Compose e workflows do n8n
- `scripts/backup.sh` - backup do PostgreSQL

## Pré-requisitos

- JDK 21
- Docker com Compose v2

## Configuração local

Crie `.env` a partir de `.env.example` e configure pelo menos as credenciais do PostgreSQL.

Principais variáveis:

- `POSTGRES_DB`, `POSTGRES_USER`, `POSTGRES_PASSWORD` e `POSTGRES_PORT`
- `SERVER_PORT`
- `JWT_SECRET_BASE64`
- `ADMIN_EMAIL` e `ADMIN_PASSWORD`
- `CORS_ORIGINS`
- `N8N_API_TOKEN`
- `WHATSAPP_PHONE_NUMBER_ID`

Em desenvolvimento, JWT temporário pode ser usado sem `JWT_SECRET_BASE64`. Em ambientes persistentes, preserve uma chave permanente.

## Executar localmente

```powershell
docker compose up -d postgres
.\mvnw.cmd spring-boot:run
```

A API local fica disponível em `http://127.0.0.1:8083`.

No Linux:

```bash
docker compose up -d postgres
./mvnw spring-boot:run
```

## Testes

Os testes usam PostgreSQL isolado com Testcontainers.

Windows:

```powershell
.\mvnw.cmd clean verify
```

Linux:

```bash
./mvnw clean verify
```

Os resultados ficam em `target/surefire-reports` e a cobertura em `target/site/jacoco/index.html`.
