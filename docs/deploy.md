# Infraestrutura e deploy

Este projeto mantém Docker, Compose, VPS, GHCR e o workflow do GitHub Actions existentes.

## Componentes

- `compose.yaml`: PostgreSQL da aplicação em desenvolvimento e homologação.
- `compose.prod.yaml`: API publicada em produção/homologação junto ao PostgreSQL existente.
- `Dockerfile`: build local da imagem Java.
- `.env.example`: modelo das variáveis da aplicação.
- `.github/workflows/ci.yaml`: testes e publicação condicionada da imagem.
- `integracoes/n8n/compose.yaml`: infraestrutura independente do n8n.
- `scripts/backup.sh`: backup próprio do PostgreSQL da aplicação.

## Configuração da VPS

Crie `.env` na raiz do projeto. Configure credenciais fortes e uma chave JWT permanente em Base64.

Variáveis obrigatórias no Compose de produção:

- `POSTGRES_DB`, `POSTGRES_USER` e `POSTGRES_PASSWORD`
- `IM_GESTAO_IMAGE`
- `JWT_SECRET_BASE64`
- `N8N_API_TOKEN`
- `WHATSAPP_PHONE_NUMBER_ID`
- `CORS_ORIGINS`
- `SERVER_PORT`

Exemplo de limites iniciais:

```dotenv
API_MEMORY_LIMIT=512m
JAVA_TOOL_OPTIONS=-Xmx256m
POSTGRES_MEMORY_LIMIT=256m
```

## Docker da aplicação

O serviço API é publicado apenas em `127.0.0.1:8083`. O proxy HTTPS do host deve encaminhar o domínio para essa porta.

```bash
cp .env.example .env
docker compose -f compose.yaml -f compose.prod.yaml config --quiet
docker compose -f compose.yaml -f compose.prod.yaml pull api
docker compose -f compose.yaml -f compose.prod.yaml up -d
```

Para build local:

```bash
docker build -t im-gestao:local .
docker compose up -d postgres
```

O PostgreSQL da aplicação permanece limitado ao loopback da VPS e usa um volume Docker persistente. Faça backup antes de atualizar versões ou migrations.

## Backup

Na raiz do projeto:

```bash
bash scripts/backup.sh
```

O script cria um arquivo PostgreSQL próprio em `backups/`.

Também pode ser executado diretamente:

```bash
docker compose exec -T postgres sh -c \
  'exec pg_dump -Fc -U "$POSTGRES_USER" "$POSTGRES_DB"' > backup.dump
```

Mantenha backups fora dos volumes acessíveis pela aplicação e teste uma restauração em banco isolado.

## Migração de banco

Antes de aplicar Flyway em banco existente:

1. Interrompa API e integrações que gravem no banco.
2. Confirme ambiente, banco e projeto Docker.
3. Gere backup restaurável.
4. Verifique o histórico `flyway_schema_history`.
5. Inicie a aplicação em janela aprovada.

Não execute `clean`, `repair` indiscriminado ou reaplicação manual de migrations já existentes.

## CI/CD

O workflow executa `./mvnw -B clean verify` em Java 21.

Em pushes, pull requests e execuções manuais, os testes são executados. Em tags `v*`, após os testes, o workflow publica no GHCR:

- `ghcr.io/pablomartinsti/im-gestao:<tag>`
- `ghcr.io/pablomartinsti/im-gestao:sha-<commit>`

A tag `latest` não é publicada.

Exemplo:

```bash
git tag -a v1.0.0 -m "Release v1.0.0"
git push origin v1.0.0
```

Autentique o usuário da VPS no GHCR antes do `pull`. Não coloque o token no Git, no `.env` ou nos workflows.

## n8n

O n8n usa infraestrutura independente em `integracoes/n8n/` e seu próprio banco PostgreSQL.

```bash
cd integracoes/n8n
cp .env.example .env
# Configure N8N_VERSION, banco, domínio e chave de criptografia.
docker compose config --quiet
docker compose up -d
```

Exponha o n8n pelo proxy HTTPS em loopback. Consulte [integracoes.md](integracoes.md) antes de importar ou ativar os workflows.
