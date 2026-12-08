# Etapa 6 — Preparação da implantação

**Situação:** configuração preparada; aguardando aprovação para validar e publicar a imagem.  
**Escopo:** construção e distribuição da imagem Docker privada. Não inclui CD nem implantação na VPS.

## Decisões

- O job existente de CI (`clean verify`) foi preservado. Tags `v*` também executam os testes; um job separado só começa após o sucesso deles e publica com `GITHUB_TOKEN` e permissão `packages: write`.
- A imagem `ghcr.io/pablomartinsti/im-gestao` recebe a tag Git versionada (a próxima publicação será `v0.1.0-rc.2`) e uma tag de commit `sha-...`. Não há publicação de `latest`.
- O pacote deve permanecer privado. A configuração GHCR e a permissão de leitura do usuário/token da VPS ainda precisam ser conferidas no GitHub.
- O Compose de produção usa uma imagem existente definida por `IM_GESTAO_IMAGE`; não contém etapa `build`. O Dockerfile original permanece disponível para build local.
- Limites iniciais configuráveis por ambiente: container Java `512m`, heap JVM `-Xmx256m`, PostgreSQL `256m`. São valores para homologação, não medições de consumo na VPS.
- A referência no `.env.example` aponta para `v0.1.0-rc.2`. A tag anterior `v0.1.0-rc.1` é preservada, sem alteração ou reutilização. Depois de aprovada e integrada a configuração, criar e publicar a nova tag `v0.1.0-rc.2` dispara os testes e, se aprovados, a publicação da imagem.
- Nenhum teste automatizado, build de imagem, login GHCR, publicação, commit, push ou operação na VPS foi executado nesta etapa.

## Validação após aprovação

Na raiz do repositório, com as variáveis de ambiente de homologação configuradas:

```bash
docker compose -f compose.yaml -f compose.prod.yaml config --quiet
docker compose -f compose.yaml -f compose.prod.yaml pull api
docker compose -f compose.yaml -f compose.prod.yaml up -d
docker compose -f compose.yaml -f compose.prod.yaml ps
docker stats --no-stream
```

Após aprovação e integração das alterações, criar e publicar a tag da nova versão:

```bash
git tag -a v0.1.0-rc.2 -m "Release v0.1.0-rc.2"
git push origin v0.1.0-rc.2
```

Confirmar no GitHub Actions o job `testes` aprovado e o job de publicação concluído; verificar também a visibilidade privada do pacote. Na VPS, autenticar no GHCR com uma credencial de leitura autorizada antes do `pull`; não armazenar tokens no `.env` ou no Git.

## Pendências antes da implantação

1. Aprovar e integrar as alterações no repositório, mantendo intacta a tag `v0.1.0-rc.1`.
2. Criar e publicar a nova tag `v0.1.0-rc.2`; confirmar os testes e a publicação da imagem no GitHub Actions.
3. Confirmar que o pacote GHCR está privado, associado ao repositório correto e acessível pela credencial de leitura da VPS.
4. Preparar e revisar o `.env` real da VPS, preservando segredos e banco existentes; confirmar `IM_GESTAO_IMAGE` e limites de memória para homologação.
5. Validar o Compose, a inicialização e o consumo de memória na VPS sem comprometer n8n, PostgreSQL do n8n, Caddy ou a API de Nota Fiscal.
6. Planejar backup/restauração e procedimento de rollback antes de qualquer troca de versão.
7. Implementar CD somente após a primeira homologação na VPS e aprovação específica.
