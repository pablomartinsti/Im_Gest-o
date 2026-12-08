# Usuários e autenticação

Este módulo autentica a equipe do IM Gestão e administra contas e perfis. O acesso administrativo à Consolidação depende das permissões verificadas aqui.

- [Fluxo e regras de acesso](#fluxo-e-regras-de-acesso)
- [Estrutura e persistência](#estrutura-e-persistência)
- [Rotas da API](#rotas-da-api)
- [Exemplos de resposta](#exemplos-de-resposta)
- [Recuperação do ADMIN](#recuperação-do-admin)
- [Testes e manutenção](#testes-e-manutenção)

## Fluxo e regras de acesso

1. Quando o banco ainda não tem um ADMIN, `AdminInicialConfig` cria essa conta na inicialização com `ADMIN_EMAIL` e `ADMIN_PASSWORD`, inclusive se já houver SECRETARIA ou USUARIO. A inicialização exige as duas variáveis nesse caso. Depois que o ADMIN existe, reiniciar preserva seu cadastro, senha e estado.
2. Envie o e-mail e a senha a `POST /api/v1/auth/login`. O serviço normaliza o e-mail, valida a senha com BCrypt e gera um JWT para a conta ativa.
3. Nas rotas protegidas, envie `Authorization: Bearer <accessToken>`. O JWT é assinado com HS256 e dura 3.600 segundos. `SegurancaConfig` verifica o emissor, a validade, a identificação e a versão do token, e consulta a conta para conferir se ela está ativa e qual é seu perfil.
4. A troca de senha e cada mudança no estado da conta invalidam os JWTs anteriores. A reativação exige novo login. Após trocar a senha, faça login novamente.

| Operação | ADMIN | SECRETARIA | USUARIO |
| --- | :---: | :---: | :---: |
| Fazer login | Sim | Sim | Sim |
| Consultar o próprio perfil | Sim | Sim | Sim |
| Trocar a própria senha | Sim | Sim | Sim |
| Listar usuários e consultar por ID | Sim | Sim, inclusive o ADMIN | Não |
| Cadastrar ADMIN pela API | Não | Não | Não |
| Cadastrar SECRETARIA ou USUARIO | Sim | Sim | Não |
| Ativar ou desativar ADMIN pela API | Não | Não | Não |
| Excluir ADMIN ou trocar seu perfil pela API | Não | Não | Não |
| Ativar ou desativar SECRETARIA ou USUARIO | Sim | Sim | Não |
| Gerenciar a Consolidação | Sim | Sim | Não |
| Consultar relatórios | Sim | Sim | Não |

A tentativa de desativar a própria conta retorna `409`. O cadastro de ADMIN pela rota de gestão retorna `403`. A alteração do estado de um ADMIN pela mesma API também retorna `403`, exceto no caso de desativação da própria conta. O ADMIN pode trocar a própria senha por `PATCH /api/v1/auth/senha`. Nas alterações de contas e senhas, o serviço verifica se o solicitante segue ativo e se a versão do JWT permanece válida. A política de senha exige pelo menos oito caracteres na criação ou troca e limita todas as entradas submetidas ao BCrypt a 72 bytes UTF-8, com custo 12.

As operações públicas de negócio são `POST /api/v1/auth/login`, `POST /api/v1/formularios` e `GET /api/v1/formularios/origens`. As demais rotas de gestão exigem JWT. As integrações n8n autenticam exclusivamente com `X-Integracao-Token`.

`CORS_ORIGINS` recebe as URLs completas do front-end, separadas por vírgula, sem barra final. O navegador pode enviar `Authorization` e `Content-Type` e ler `Location`. A autenticação usa o cabeçalho Bearer em uma sessão sem cookies. Uma falha de autenticação retorna `401` e uma operação fora das permissões retorna `403`. Consulte a [configuração da credencial do n8n](../../integracoes/n8n/README.md).

## Estrutura e persistência

| Classe | Responsabilidade |
| --- | --- |
| `usuarios.controller.AuthController` | Login, consulta da própria conta e alteração de senha. |
| `usuarios.controller.UsuarioController` | Cadastro, consulta e ativação de usuários. |
| `usuarios.service.UsuarioService` | Regras de conta, verificação de senha, geração de JWT e transações. |
| `usuarios.repository.UsuarioRepository` | Consulta de contas, inclusive com bloqueio para troca de senha e ativação. |
| `usuarios.entity.Usuario` e `usuarios.enums.PerfilUsuario` | Estado e perfil da conta. |
| `config.SegurancaConfig` e `config.AdminInicialConfig` | Segurança global, BCrypt, CORS e criação inicial. |
| `exception.ApiExceptionHandler` | Respostas de erro dos controllers. |

A migration `V10__criar_usuarios.sql` define `usuarios`. A V13 inclui `USUARIO` entre os perfis aceitos. A migration `V14__garantir_admin_unico.sql` usa um índice único parcial para limitar o perfil `ADMIN` a uma conta, inclusive quando está inativa. Se houver múltiplos administradores, a migration é interrompida com uma mensagem de inconsistência e as contas podem ser revisadas pelo responsável. [Índices parciais no PostgreSQL 17](https://www.postgresql.org/docs/17/indexes-partial.html).

A tabela guarda `id` UUID, `nome`, `email` único e normalizado, `senha_hash` com BCrypt, `perfil`, `ativo`, `criado_em` e `versao_token`. `versao_token` revoga JWTs anteriores quando a senha ou o estado muda. A resposta de usuário contém dados de cadastro e o perfil. Senha e hash ficam fora da resposta. A tabela vale para toda a aplicação e não possui chave estrangeira para as tabelas de Consolidação.

## Rotas da API

A URL local padrão é `http://localhost:8083`. Use `Content-Type: application/json` em requisições com corpo. Todos os exemplos são fictícios. O [OpenAPI](../openapi.json) contém os esquemas.

Para chamadas manuais, consulte o [OpenAPI](../openapi.json) e use dados de teste. Não grave senhas ou tokens reais em arquivos de requisições locais.

| Método e rota | Finalidade e acesso | Parâmetros e entrada | Sucesso | Erros principais |
| --- | --- | --- | --- | --- |
| `POST /api/v1/auth/login` | Autenticar conta ativa. Público. | JSON obrigatório com `email` válido de até 254 caracteres e `senha` não vazia de até 72 bytes UTF-8. | `200` [JWT e conta](#jwt-e-conta) | `400` corpo inválido, `401` credenciais inválidas ou conta inativa. |
| `GET /api/v1/auth/me` | Consultar a conta da sessão. Qualquer perfil com JWT. | Sem parâmetros ou corpo. A conta vem do token. | `200` [Usuário](#usuário) | `401` JWT ausente, inválido, expirado ou revogado, `403` origem bloqueada pela política CORS, `404` usuário não encontrado. |
| `PATCH /api/v1/auth/senha` | Trocar a própria senha. Qualquer perfil com JWT. | JSON obrigatório com `atual` não vazia de até 72 bytes UTF-8 e `nova` de pelo menos 8 caracteres e até 72 bytes UTF-8. | `204` sem corpo | `400` corpo ou senha nova inválida, `401` JWT inválido ou senha atual incorreta, `403` origem bloqueada pela política CORS, `404` usuário não encontrado. |
| `GET /api/v1/usuarios` | Listar todas as contas. ADMIN ou SECRETARIA com JWT. | Query opcional `page`, `size`, `sort`. Sem corpo. | `200` [Página de usuários](#página-de-usuários) | `400` parâmetro inválido, `401` JWT inválido, `403` perfil insuficiente. |
| `POST /api/v1/usuarios` | Criar conta ativa. ADMIN ou SECRETARIA com JWT. | JSON obrigatório com `nome` de até 150 caracteres, `email` válido de até 254 caracteres, `senha` de pelo menos 8 caracteres e até 72 bytes UTF-8, e `perfil` com `SECRETARIA` ou `USUARIO`. | `201` [Usuário](#usuário) e `Location` | `400` dados inválidos, `401` autenticação inválida, `403` perfil insuficiente ou cadastro de ADMIN pela API, `409` e-mail em uso. |
| `GET /api/v1/usuarios/{id}` | Consultar conta por UUID. ADMIN ou SECRETARIA com JWT. | `id` obrigatório na rota. Sem corpo. | `200` [Usuário](#usuário) | `400` UUID inválido, `401` JWT inválido, `403` perfil insuficiente, `404` usuário ausente. |
| `PATCH /api/v1/usuarios/{id}/ativo` | Ativar ou desativar SECRETARIA ou USUARIO. ADMIN ou SECRETARIA com JWT. | `id` obrigatório na rota e booleano `ativo` obrigatório no JSON. | `200` [Usuário](#usuário) | `400` UUID ou corpo inválido, `401` autenticação inválida, `403` perfil insuficiente ou alteração do estado de ADMIN pela API, `404` usuário ausente, `409` tentativa de desativar a própria conta. |

Na listagem, `page` começa em 0, `size` tem padrão 20 e máximo 100 e `sort` aceita `campo,asc` ou `campo,desc`, inclusive repetido. Exemplo de consulta `GET /api/v1/usuarios?page=0&size=20&sort=nome,asc`.

### Exemplos de requisição

**Login**

```json
{"email":"secretaria@example.test","senha":"exemplo-ficticio-01"}
```

**Troca de senha**

```json
{"atual":"exemplo-ficticio-01","nova":"exemplo-ficticio-02"}
```

**Cadastro de usuário**

```json
{"nome":"Secretaria Teste","email":"secretaria@example.test","senha":"exemplo-ficticio-01","perfil":"SECRETARIA"}
```

**Ativação ou desativação**

```json
{"ativo":false}
```

## Exemplos de resposta

### Usuário

Na desativação, a resposta traz `ativo: false`. O `Location` do cadastro aponta para `GET /api/v1/usuarios/{id}`.

```json
{
  "id": "00000000-0000-4000-8000-000000000010",
  "nome": "Secretaria Teste",
  "email": "secretaria@example.test",
  "perfil": "SECRETARIA",
  "ativo": true,
  "criadoEm": "2026-12-04T14:00:00Z"
}
```

### JWT e conta

```json
{
  "accessToken": "TOKEN_ILUSTRATIVO",
  "tokenType": "Bearer",
  "expiresIn": 3600,
  "usuario": {
    "id": "00000000-0000-4000-8000-000000000010",
    "nome": "Secretaria Teste",
    "email": "secretaria@example.test",
    "perfil": "SECRETARIA",
    "ativo": true,
    "criadoEm": "2026-12-04T14:00:00Z"
  }
}
```

### Página de usuários

```json
{"content":[],"page":{"size":20,"number":0,"totalElements":0,"totalPages":0}}
```

### Erros

O filtro de segurança pode devolver `401` ou `403` com corpo vazio. Trate primeiro o status HTTP. Quando a requisição chega ao controller, erros tratados usam `application/problem+json`. A validação de campos pode incluir o objeto `erros`.

```json
{
  "type": "about:blank",
  "title": "Dados inválidos",
  "status": 400,
  "detail": "Confira os campos informados.",
  "instance": "/api/v1/usuarios",
  "erros": {"nome":"não deve estar em branco"}
}
```

## Recuperação do ADMIN

Se o ADMIN ainda conhece a senha atual, use `PATCH /api/v1/auth/senha`. As variáveis `ADMIN_EMAIL` e `ADMIN_PASSWORD` só provisionam uma conta ausente. Para recuperar uma conta existente sem acesso, use o procedimento abaixo fora da API.

1. Faça a recuperação com autorização do responsável, em uma janela de manutenção. Confira o ambiente e o banco de destino, gere um backup com o [script do projeto](../../scripts/backup.sh), apontado para o ambiente correto, e confirme que ele pode ser restaurado. Use uma sessão administrativa protegida.
2. Consulte as contas ADMIN pelo UUID, e-mail e estado. Se não houver ADMIN, forneça `ADMIN_EMAIL` e `ADMIN_PASSWORD` na próxima inicialização. Use um e-mail que ainda não esteja cadastrado. Se houver mais de um, siga a [reconciliação de cadastros legados](#se-a-v14-encontrar-múltiplos-administradores) antes de recuperar a conta.

   ```sql
   SELECT id, email, ativo
   FROM usuarios
   WHERE perfil = 'ADMIN'
   ORDER BY id;
   ```

3. Para o ADMIN existente, gere localmente um hash da nova senha com `BCryptPasswordEncoder(12)`, em ferramenta de manutenção confiável com entrada protegida. A senha deve ter pelo menos 8 caracteres e até 72 bytes UTF-8. Passe somente o hash ao banco como parâmetro vinculado. Garanta que o cliente e o servidor não registrem os valores dos parâmetros, mesmo em erros. Mantenha a senha e o hash fora de histórico de comandos, logs e arquivos do projeto. [BCrypt no Spring Security](https://docs.spring.io/spring-security/reference/features/integrations/cryptography.html) · [Logging de parâmetros no PostgreSQL 17](https://www.postgresql.org/docs/17/runtime-config-logging.html).

4. Em uma transação, confirme que há exatamente um ADMIN e que seu UUID é o aprovado. Execute a atualização abaixo com parâmetros vinculados pelo cliente. Ajuste a sintaxe dos parâmetros ao cliente SQL utilizado. Informe `reativar` como `false` para preservar o estado e como `true` somente se a reativação tiver sido aprovada.

   ```sql
   BEGIN;
   LOCK TABLE usuarios IN SHARE ROW EXCLUSIVE MODE;

   SELECT id, email, ativo
   FROM usuarios
   WHERE perfil = 'ADMIN'
   FOR UPDATE;

   UPDATE usuarios
   SET senha_hash = :novo_hash,
       versao_token = versao_token + 1,
       ativo = CASE WHEN :reativar THEN TRUE ELSE ativo END
   WHERE id = :admin_id
     AND perfil = 'ADMIN'
     AND (SELECT count(*) FROM usuarios WHERE perfil = 'ADMIN') = 1
   RETURNING id, email, ativo, versao_token;
   ```

   Execute `COMMIT` somente se a atualização retornar exatamente a conta aprovada. Em caso de divergência, execute `ROLLBACK`. O incremento de `versao_token` revoga os JWTs anteriores.

5. Com a conta ativa, confirme o login e consulte `GET /api/v1/auth/me` com o token novo. A resposta deve mostrar o mesmo UUID com perfil `ADMIN`. Remova os valores de provisionamento do ambiente após validar o acesso.

### Se a V14 encontrar múltiplos administradores

A V14 informa a inconsistência e deixa a decisão de acesso com o responsável. Em manutenção e com backup, liste os ADMINs e confirme por UUID a conta que manterá o perfil. Com autorização explícita, reclassifique em transação cada conta excedente para `SECRETARIA` ou `USUARIO`, conforme o acesso aprovado, e incremente seu `versao_token` para revogar sessões antigas. Esse procedimento preserva os cadastros. Confira que apenas o UUID escolhido ficou com perfil `ADMIN` e retome a atualização normal do Flyway.

## Testes e manutenção

- `UsuarioControllerTests` cobre normalização e autenticação por e-mail, credenciais inválidas, conta inativa, cadastro duplicado, consulta, paginação, permissões, senha atual incorreta e ausência de hash nas respostas. `SegurancaERelatorioTests` mantém cenários de JWT, BCrypt, CORS e proteção transversal. Consulte no [README do sistema](../../README.md) o comando de validação e o relatório JaCoCo (`target/site/jacoco/index.html` após `verify`).
- O emissor JWT continua `im-consolidacao` para preservar tokens emitidos antes desta refatoração; não é necessário alterá-lo nesta entrega. Preserve `JWT_SECRET_BASE64` e os registros de `usuarios`, inclusive `versao_token`, ao mudar de ambiente para manter JWTs ainda válidos. Se uma mudança futura de emissor for necessária, deverá haver uma transição que aceite temporariamente os dois emissores. Em desenvolvimento, a chave não configurada é regenerada a cada início. O Compose de produção exige chave permanente.
- Na validação da Etapa 1/7, confira login dos três perfis, rotas públicas, limites da SECRETARIA, isolamento de USUARIO, revogação de tokens, provisionamento idempotente do ADMIN, senha própria desse perfil, proteção da conta nas rotas de gestão, unicidade no PostgreSQL, limites da senha em UTF-8 e autenticação exclusiva do n8n. A suíte precisa ser executada com Java 21 e PostgreSQL isolado pelo Testcontainers.
- Mantenha senhas, JWTs e chaves fora do Git e dos logs. Para perda de acesso, siga a [recuperação do ADMIN](#recuperação-do-admin).
- Antes de mudar rotas, perfis ou formatos de resposta, revise o contrato do front-end e o [OpenAPI](../openapi.json).
