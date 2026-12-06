# Migrações

Migrations Flyway aplicadas na subida do backend. O Hibernate só valida o esquema (`ddl-auto: validate`).

| Versão | Conteúdo |
| --- | --- |
| V1 | `usuario`, `ativo` e `carteira` |
| V2 | `ordem` |
| V3 | `posicao` e reservas de ordens |
| V4 | Sequência de chegada por ativo (livro de ofertas) |
| V5 | `negociacao` |
| V6 | Status `EXECUTADA` |
| V7 | Sessões do Spring Session JDBC |
| V8 | `agente`, `atividade_agente` e `evento_economico` |
| V9 | `conexao_cliente` e chave de idempotência das ordens |
| V10 | Código de rastreio das ordens |
| V11 | Preço médio da posição (`posicao.preco_medio`), preenchido nas posições existentes |

- Para mudar o esquema, crie uma nova versão (`V11__descricao.sql`). Não edite migrations já aplicadas.
- As migrations não criam ativos. Use `backend/scripts/dados-demonstracao.sql`.
- O modelo completo está no [DER](../../../../../../docs/03-database/der.md).
