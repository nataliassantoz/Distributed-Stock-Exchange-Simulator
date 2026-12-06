# DER: modelo de dados

## 1. Objetivo

Descrever o modelo relacional implementado no PostgreSQL 17 pelas migrations Flyway V1 a V11 (`backend/src/main/resources/db/migration`). A primeira versão deste documento ([issue #6](https://github.com/nataliassantoz/Distributed-Stock-Exchange-Simulator/issues/6)) era o modelo planejado. A seção 6 lista o que mudou na implementação.

O Hibernate apenas valida o modelo (`ddl-auto: validate`). Toda mudança de esquema passa por uma nova migration.

## 2. Diagrama entidade-relacionamento

```mermaid
erDiagram
    USUARIO ||--|| CARTEIRA : possui
    USUARIO ||--o{ POSICAO : tem
    ATIVO ||--o{ POSICAO : compoe
    USUARIO ||--o{ ORDEM : envia
    ATIVO ||--o{ ORDEM : negociado_em
    ORDEM ||--o{ NEGOCIACAO : compra
    ORDEM ||--o{ NEGOCIACAO : venda
    USUARIO ||--o| AGENTE : e
    AGENTE ||--o{ ATIVIDADE_AGENTE : registra
    ATIVO ||--o{ ATIVIDADE_AGENTE : envolve
    ORDEM |o--o{ ATIVIDADE_AGENTE : gerada_por
    ATIVO ||--o{ EVENTO_ECONOMICO : afeta
    USUARIO ||--o{ CONEXAO_CLIENTE : abre

    USUARIO {
        bigint id PK
        varchar nome
        varchar email UK
        varchar senha_hash
        varchar tipo "HUMANO ou AGENTE"
        numeric saldo_caixa
        numeric saldo_reservado
    }
    CARTEIRA {
        bigint id PK
        bigint usuario_id FK,UK
    }
    ATIVO {
        bigint id PK
        varchar ticker UK
        varchar nome
        numeric preco_inicial
        numeric preco_atual
        int quantidade_total
        bigint ultima_sequencia_ordem
    }
    POSICAO {
        bigint id PK
        bigint usuario_id FK
        bigint ativo_id FK
        int quantidade
        int quantidade_reservada
        numeric preco_medio
    }
    ORDEM {
        bigint id PK
        bigint usuario_id FK
        bigint ativo_id FK
        varchar tipo "COMPRA ou VENDA"
        int quantidade_original
        int quantidade_restante
        numeric preco_limite
        varchar status "PENDENTE, CANCELADA ou EXECUTADA"
        timestamptz criada_em
        boolean reserva_ativa
        bigint sequencia_chegada
        varchar chave_idempotencia
        varchar rastreio
    }
    NEGOCIACAO {
        bigint id PK
        bigint ordem_compra_id FK
        bigint ordem_venda_id FK
        int quantidade
        numeric preco_execucao
        timestamptz executada_em
    }
    AGENTE {
        bigint id PK
        bigint usuario_id FK,UK
        varchar perfil UK
        boolean executando
    }
    ATIVIDADE_AGENTE {
        bigint id PK
        bigint agente_id FK
        bigint ativo_id FK
        bigint ordem_id FK
        varchar acao
        int quantidade
        numeric preco
        varchar resultado
        varchar motivo
        timestamptz criada_em
    }
    EVENTO_ECONOMICO {
        bigint id PK
        bigint ativo_id FK
        varchar tipo
        numeric variacao_percentual
        varchar descricao
        numeric preco_referencia_anterior
        numeric preco_referencia
        timestamptz disparado_em
    }
    CONEXAO_CLIENTE {
        bigint id PK
        bigint usuario_id FK
        varchar sessao_id
        varchar conexao_id UK
        timestamptz conectada_em
        timestamptz desconectada_em
        varchar motivo
        int codigo_fechamento
    }
```

As tabelas `spring_session` e `spring_session_attributes` (V7) seguem o esquema padrão do Spring Session JDBC e guardam as sessões HTTP. Elas não aparecem no diagrama.

## 3. Tabelas

| Tabela | Migration | Finalidade |
| --- | --- | --- |
| `usuario` | V1 | Investidores humanos e agentes, com credenciais e caixa (`saldo_caixa`, `saldo_reservado`) |
| `carteira` | V1 | Carteira de cada usuário (1:1) |
| `ativo` | V1, V4 | Ações negociáveis, preço atual e contador da sequência de chegada das ordens |
| `posicao` | V3, V11 | Quantidade, reserva e preço médio de cada ativo por usuário |
| `ordem` | V2, V3, V4, V6, V9, V10 | Ordens limitadas, com status, reserva, sequência, chave de idempotência e código de rastreio |
| `negociacao` | V5 | Execuções entre uma ordem de compra e uma de venda |
| `spring_session`, `spring_session_attributes` | V7 | Sessões HTTP persistentes |
| `agente`, `atividade_agente` | V8 | Agentes automatizados, situação e histórico de decisões |
| `evento_economico` | V8 | Eventos disparados, com a referência antes e depois |
| `conexao_cliente` | V9 | Histórico das conexões WebSocket e o motivo de cada encerramento |

## 4. Integridade

1. **Unicidade:**
   - `usuario.email`, `ativo.ticker` e `carteira.usuario_id`;
   - `(usuario_id, ativo_id)` em `posicao`;
   - `(ativo_id, sequencia_chegada)` em `ordem`;
   - `(usuario_id, chave_idempotencia)` em `ordem`;
   - `agente.usuario_id`, `agente.perfil` e `conexao_cliente.conexao_id`.
2. **Valores válidos (`CHECK`):**
   - preços e quantidades de ordens e negociações positivos;
   - `saldo_caixa >= 0` e `0 <= saldo_reservado <= saldo_caixa`;
   - `0 <= quantidade_reservada <= quantidade`;
   - `preco_medio` nulo ou positivo;
   - `0 <= quantidade_restante <= quantidade_original`;
   - variação do evento entre 0 e 50%.
3. **Domínios (`CHECK ... IN`):** `usuario.tipo`, `ordem.tipo`, `ordem.status`, `agente.perfil`, `atividade_agente.acao`, `atividade_agente.resultado`, `evento_economico.tipo` e `conexao_cliente.motivo`.
4. **Negociação:** as ordens de compra e de venda são diferentes (`CHECK`). Que sejam do mesmo ativo, de lados opostos e de investidores distintos é garantido pela transação do Matching Engine.
5. **Histórico preservado:** todas as chaves estrangeiras usam `ON DELETE RESTRICT`. Ordens, negociações e atividades nunca são apagadas em cascata.
6. **Concorrência:** as constraints são a última barreira. A ordem dos locks e as transações estão no [modelo de consistência](../02-architecture/consistency-model.md).

## 5. Índices

| Índice | Uso |
| --- | --- |
| `ix_ordem_processamento (ativo_id, status, reserva_ativa)` | Montar o livro e procurar contrapartes |
| `ix_ordem_usuario (usuario_id)` | Ordens do investidor |
| `uk_ordem_chave_idempotencia (usuario_id, chave_idempotencia)` | Detectar reenvio |
| `ix_ordem_rastreio (rastreio)` | Rastreamento da ordem |
| `ix_negociacao_ordem_compra` e `ix_negociacao_ordem_venda` | Negociações por ordem e por investidor |
| `ix_atividade_agente_agente (agente_id, id)` | Últimas decisões de um agente |
| `ix_conexao_cliente_usuario (usuario_id, id)` | Histórico de conexões e última desconexão |

## 6. Diferenças em relação ao modelo planejado

| Planejado | Implementado | Motivo |
| --- | --- | --- |
| `POSICAO_CARTEIRA` ligada a `CARTEIRA` | `posicao` ligada a `usuario` | O dono das reservas e dos locks é o usuário; ligar direto evita um join em toda operação |
| `EVENTO_ATIVO` (eventos N:N com ativos) | `evento_economico.ativo_id` | Cada evento de queda afeta um ativo |
| Perfis Conservador, Moderado e Agressivo em `usuario` | Tabela `agente` com Conservador e Agressivo | Separa a situação do agente (`executando`) dos dados de usuário |
| Preço médio na posição | `posicao.preco_medio` (V11) | Custo médio ponderado das compras, usado no lucro/prejuízo da Carteira. A V11 preencheu as posições existentes pela média das compras já registradas |
| — | `spring_session*`, `conexao_cliente`, `atividade_agente`, `chave_idempotencia`, `rastreio` | Sessões persistentes (R9 e R11), detecção de falhas (R11), auditoria dos agentes (R10), idempotência (R11) e observabilidade (R13) |

## 7. Referências

- [Regras de mercado](../01-business/market-rules.md)
- [Modelo de consistência](../02-architecture/consistency-model.md)
- [Especificação da API](../04-api/api-specification.md)
