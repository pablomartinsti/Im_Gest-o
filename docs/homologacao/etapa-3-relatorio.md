# Relatório final de homologação — Etapa 3/7

**Data:** 2026-12-07  
**Aplicação:** IM Gestão — API Java 21 / Spring Boot  
**Parecer:** **APROVADA COM RESSALVA TÉCNICA**

## Resumo executivo

Foram exercitadas por HTTP as **37 operações distintas por método e rota** descritas no OpenAPI, em ambiente local isolado com PostgreSQL. Os fluxos de autenticação e autorização, formulários, recorrência, importação, triagem e correção, atendimentos, disparos simulados, eventos, relatórios e integração autenticada foram verificados.

A aplicação iniciou com Java 21.0.12.1, ficou acessível na porta 8083 e aplicou as 15 migrations em um PostgreSQL temporário. As operações de WhatsApp foram simuladas pela API; não houve envio de mensagens reais nem execução dos workflows do n8n.

O `clean verify` informado pelo usuário não foi repetido. Os relatórios Surefire existentes confirmam **117 testes, 0 falhas, 0 erros e 0 ignorados**. O JaCoCo existente reporta 90,6% de instruções e 90,3% de linhas.

## Ambiente, inicialização e limpeza

- JDK utilizado: **21.0.12.1**.
- PostgreSQL temporário: versão **17.12**, container `im-gestao-final-20261207-0005`, sem mounts/volumes; Flyway aplicou com sucesso as migrations **1 a 15**.
- API: `http://127.0.0.1:8083`; inicialização concluída em **8,612 s**. `GET /api/v1/formularios/origens` retornou **200** sem autenticação; consulta autenticada também retornou **200**.
- Foram usados apenas dados fictícios, token de integração fictício e identificadores comerciais fictícios. Nenhum workflow n8n foi chamado.
- Após a validação, o processo Java e o container temporário foram encerrados/removidos. As portas 8083 e 56257 ficaram sem listeners. O PostgreSQL preexistente `im-gestao-postgres-1` permaneceu ativo e respondeu ao `pg_isready`.
- A planilha temporária usada na importação foi removida. O container não tinha mounts; nenhum volume ou rede preexistente foi removido.
- O processo Maven de execução terminou com código de falha após o encerramento deliberado da JVM na limpeza. A aplicação já havia iniciado, atendido as requisições e aplicado as migrations; não foi uma falha funcional de inicialização.

## Operações e cenários

**Resultado: 37/37 operações exercitadas.** Os status negativos observados foram os esperados para cada cenário, incluindo 400, 401, 403, 409 e 204.

| Área | Resultado |
| --- | --- |
| Login, perfis e permissões | ADMIN, SECRETARIA e USUARIO autenticaram; acesso restrito foi negado ao perfil sem permissão. A tentativa de criar um segundo ADMIN foi negada. O PostgreSQL confirmou um único ADMIN ativo. |
| Usuários e origens | Listagem, criação, consulta, ativação/desativação, origem ativa/inativa e validações de duplicidade foram exercitadas. |
| Formulários, contatos e recorrência | Campos obrigatórios, decisões CONVERSAO/RECONCILIACAO, cadastro único pelo telefone e histórico foram verificados. Uma submissão recorrente com identidade compatível vinculou-se ao atendimento ativo existente e não reiniciou o primeiro disparo. |
| Concorrência de formulários | Oito submissões simultâneas com o mesmo telefone e nome produziram oito IDs de formulário, um contato, um atendimento e sete formulários marcados como recorrentes; houve apenas um atendimento ativo. |
| Conflito de identidade | Uma submissão com telefone existente, mas nome diferente, foi preservada em triagem como `TELEFONE_EM_USO`, sem criar outro contato ou atendimento. Esse comportamento foi tratado como proteção contra associação indevida. |
| Importação Excel | Dois registros fictícios foram processados; duplicidade, dados complementares, registro pendente e posterior correção/reprocessamento foram exercitados. A reimportação duplicada não gerou outro contato. |
| Correção e auditoria | A correção positiva de origem de formulário legado respondeu 200, preservou os dados originais e o status e registrou responsável e data. Correção de telefone que causaria duplicidade foi recusada. |
| Reserva concorrente | Oito reservas paralelas para o mesmo contato resultaram em uma resposta 201, sete respostas 204 e uma tentativa persistida. |
| Falhas e nova tentativa | Foram simuladas falhas elegíveis, de destinatário, de pagamento/configuração/template e desconhecidas. Código e descrição originais foram retidos; a API apresentou motivo e orientação em português. Resultados inelegíveis ou desconhecidos bloquearam o reenvio. A solicitação elegível exigiu ação manual da SECRETARIA; não houve reenvio automático. |
| Eventos WhatsApp | Eventos de envio, entrega, leitura, resposta e falha foram processados. Duplicata foi idempotente; evento atrasado ficou associado à tentativa correspondente. |
| Atendimento manual e finalização | Atendimento manual foi iniciado sem exigir correção ou reenvio, com responsável e data registrados. Conclusão/encerramento foram exercitados; reabertura de atendimento finalizado foi bloqueada. |
| Integração n8n | Token ausente/incorreto retornou 401 e token fictício correto autorizou os endpoints. Nenhum workflow foi executado. |
| Relatórios | Resumo e filtros responderam 200. Novas tentativas bem-sucedidas aparecem separadas de contatos únicos e de falhas. |

### Integridade observada no PostgreSQL temporário

- A migration **V15** foi aplicada.
- O índice único parcial `uq_atendimentos_contato_ativo` estava presente.
- ADMIN ativo: **1**; telefones duplicados: **0**; contatos com mais de um atendimento ativo: **0**.
- Foram registrados cinco tipos de evento: `ENVIADO`, `ENTREGUE`, `LIDO`, `RESPONDIDO` e `FALHA`.
- O relatório da API ao final da execução retornou 29 formulários no período, 13 contatos únicos, 26 conversões, 3 reconciliações, 11 contatos novos, 2 recorrentes, 8 pendências de triagem, 1 atendimento iniciado manualmente, 6 falhas e **1 nova tentativa**.
- O resumo de tentativas incluiu duas reservas sintéticas ainda em `EM_ENVIO` no snapshot de encerramento. Uma delas veio de uma chamada de exploração sem `contatoId`, que reservou o próximo contato elegível; nenhuma delas provocou envio externo. Ambas e todos os dados fictícios foram descartados com o container temporário.

## Testes automatizados e cobertura

O usuário informou que o `clean verify` foi concluído com sucesso antes desta homologação. Não foi repetido. A conferência dos relatórios existentes em `target/surefire-reports` encontrou 14 suítes, totalizando **117 testes, 0 falhas, 0 erros e 0 ignorados**. Os relatórios foram gerados em 2026-12-06.

Cobertura do JaCoCo existente (`target/site/jacoco/jacoco.xml`, gerado em 2026-12-06):

| Métrica | Cobertos / total | Cobertura |
| --- | ---: | ---: |
| Instruções | 6.745 / 7.446 | 90,6% |
| Branches | 527 / 758 | 69,5% |
| Linhas | 1.298 / 1.438 | 90,3% |
| Complexidade | 498 / 712 | 69,9% |
| Métodos | 303 / 316 | 95,9% |
| Classes | 92 / 93 | 98,9% |

## Ressalva e riscos

1. **Categoria detalhada de template no PostgreSQL:** a API retornou a classificação detalhada `TEMPLATE` e orientação específica. A constraint existente da V15 aceita apenas `DESTINATARIO`, `INTEGRACAO` e `DESCONHECIDA`; por isso o PostgreSQL persiste `INTEGRACAO` para essa falha, enquanto a API deriva a classificação detalhada a partir do código. O comportamento apresentado ao consumidor foi validado, mas a categoria detalhada não fica persistida como valor próprio. Alterar esse contrato exigiria mudança de schema/migration e não foi feito nesta homologação.
2. **Integração externa:** entrega real e interpretação de payloads recebidos diretamente da Meta não foram verificadas, pois mensagens e workflows externos permaneceram desativados.
3. **Registros do ambiente temporário:** a contagem de oito pendências inclui registros fictícios usados para validar conflito de identidade/triagem. Esses registros não persistiram fora do banco isolado, que foi removido.

## Documentação e artefatos Postman

README principal, documentação dos módulos, OpenAPI e `.env.example` já haviam sido atualizados anteriormente; não foram alterados nesta homologação. A coleção Postman auxiliar foi usada como referência de rotas e payloads em etapa anterior e foi removida do workspace a pedido do usuário. Ela não faz parte do projeto.

## Veredicto final

```yaml
startup: PASS — Java 21.0.12.1; API acessível; 15 migrations aplicadas no PostgreSQL isolado
api: PASS — 37 de 37 operações exercitadas
concurrency: PASS — um contato/atendimento ativo por identidade; uma reserva entre oito concorrentes
business_flows: PASS — recorrência, triagem, correção, reenvio, eventos, atendimento manual e finalização
automated_tests: PASS — 117 aprovados, 0 falhas, 0 erros, 0 ignorados (clean verify informado pelo usuário; não repetido)
coverage: 90.6% instruções; 90.3% linhas
cleanup: PASS — API e PostgreSQL temporário removidos; PostgreSQL preexistente preservado
overall: APROVADA COM RESSALVA TÉCNICA — categoria TEMPLATE é derivada na API, mas persistida como INTEGRACAO no PostgreSQL
```

**A Etapa 3/7 foi encerrada na data deste relatório. A homologação funcional da Etapa 4 foi registrada posteriormente em [etapa-4-relatorio.md](etapa-4-relatorio.md).**
