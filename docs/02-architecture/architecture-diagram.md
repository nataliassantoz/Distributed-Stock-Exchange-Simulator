# Arquitetura da solução

## 1. Objetivo

Descrever a arquitetura implementada: componentes, implantação em contêineres, protocolos e fluxos principais ([issues #5](https://github.com/nataliassantoz/Distributed-Stock-Exchange-Simulator/issues/5) e [#55](https://github.com/nataliassantoz/Distributed-Stock-Exchange-Simulator/issues/55)).

## 2. Visão de implantação

```mermaid
%%{init: {"flowchart": {"curve": "basis", "nodeSpacing": 60, "rankSpacing": 70}}}%%
flowchart LR
    subgraph Clientes
        B1[Navegador do investidor A]
        B2[Navegador do investidor B]
    end

    subgraph Docker["Docker Compose (rede interna)"]
        NG["frontend<br/>Nginx + Home Broker Vue<br/>:8081"]
        BE["backend<br/>Spring Boot 4 / Java 21<br/>:8080"]
        PG[("stock-exchange-postgres<br/>PostgreSQL 17<br/>volume postgres_data")]
    end

    B1 -- "HTTP: páginas, REST e WebSocket" --> NG
    B2 -- "HTTP: páginas, REST e WebSocket" --> NG
    NG -- "proxy /api, /ordens, /mercado e /ws" --> BE
    BE -- "JDBC (HikariCP)" --> PG
```

| Contêiner | Imagem | Responsabilidade |
| --- | --- | --- |
| `frontend` | `nginx-unprivileged` com o build do Vite | Serve o Home Broker. Encaminha a API e o WebSocket para o backend, deixando uma origem só (sem CORS, cookie `SameSite=Strict`). Envia cabeçalhos de segurança (CSP e outros) e bloqueia `/actuator` |
| `backend` | `eclipse-temurin:21-jre` | API REST, WebSocket, Matching Engine, agentes, sessões, auditoria e métricas |
| `stock-exchange-postgres` | `postgres:17` | Fonte oficial do estado: usuários, ativos, posições, ordens, negociações, sessões, agentes, eventos e conexões |

A ordem de subida segue os healthchecks: banco, depois backend (`/actuator/health`), depois front. Os contêineres rodam sem root, com sistema de arquivos somente leitura, `cap_drop: ALL` e limite de memória. Detalhes em [segurança e contêineres](../05-tests/seguranca-e-conteineres.md).

## 3. Componentes do backend

```mermaid
%%{init: {"flowchart": {"curve": "basis", "nodeSpacing": 50, "rankSpacing": 60}}}%%
flowchart TD
    HB[Home Broker] -->|REST + CSRF| SEC[Spring Security<br/>sessão JDBC, CSRF, limite de login]
    HB <-->|WebSocket /ws/mercado| WS[MercadoWebSocketHandler<br/>heartbeat e registro de conexões]
    SEC --> CTRL[Controllers REST]
    CTRL --> ORD[OrdensService<br/>validação, reserva e idempotência]
    AG[Agentes automatizados<br/>Conservador e Agressivo] -->|mesmas regras| ORD
    EV[Eventos econômicos] -->|preço de referência| AG
    ORD --> ME[Matching Engine<br/>livro de ofertas preço-tempo]
    ME --> LIQ[Liquidação<br/>saldo, carteira e preço do ativo]
    ORD & LIQ -->|transação com lock do ativo| DB[(PostgreSQL)]
    LIQ -.->|eventos após o commit| WS
    EV -.->|EVENTO_ECONOMICO| WS
    ORD -.-> OBS[Observabilidade<br/>logs por ordem, rastro, métricas e auditoria]
```

| Componente | Responsabilidade |
| --- | --- |
| **Spring Security + Spring Session JDBC** | Sessão por cookie `SESSION` guardada no banco, CSRF, limite de tentativas de login e auditoria de recusas |
| **Controllers REST** | Expõem a [API](../04-api/api-specification.md). O dono dos recursos sempre vem da sessão |
| **OrdensService** | Valida a ordem, reserva saldo ou ações, atribui a sequência de chegada, aplica a `Idempotency-Key` e chama o Matching Engine |
| **Matching Engine e livro de ofertas** | Procura contrapartes por preço e chegada; executa total ou parcialmente pelo preço da ordem que já estava no livro ([regras](../04-trading/matching-engine.md)) |
| **Liquidação** | Transfere dinheiro e ações, libera a diferença da reserva e atualiza o preço do ativo, tudo na mesma transação |
| **WebSocket** | Envia `MERCADO_ATUALIZADO`, `ORDEM_ATUALIZADA` (só ao dono), `EVENTO_ECONOMICO` e `INVESTIDORES_CONECTADOS` depois do commit; `ORDEM_RECUSADA` (só ao dono) na recusa; `SALA_MERCADO` quando um investidor entra ou sai da sala. Detecta quedas por heartbeat |
| **Agentes e eventos** | Investidores automatizados com estratégias próprias, que reagem ao preço de referência alterado pelos eventos ([detalhes](../04-trading/agentes-e-eventos.md)) |
| **Observabilidade** | `correlacaoId` por requisição, `rastreio` por ordem, logs JSON (`mercado.ordens` e `mercado.seguranca`), métricas Micrometer e `/api/monitoramento` |

## 4. Protocolos

| Comunicação | Protocolo | Por quê |
| --- | --- | --- |
| Navegador → sistema | HTTP/1.1 com JSON (REST) | Operações pedido-resposta: login, ordens, consultas |
| Sistema → navegador | WebSocket (texto JSON) | Avisos imediatos de preço, ordens e eventos, sem o cliente ficar perguntando |
| Backend → banco | JDBC (PostgreSQL) | Transações ACID e locks de linha |
| Saúde dos contêineres | HTTP `/actuator/health` | Usado pelo Compose para ordenar a subida |

## 5. Fluxos principais

### 5.1. Envio e execução de uma ordem

```mermaid
sequenceDiagram
    participant C as Home Broker
    participant API as OrdensService
    participant ME as Matching Engine
    participant DB as PostgreSQL
    participant WS as WebSocket
    C->>API: POST /ordens (CSRF, Idempotency-Key)
    API->>DB: lock do ativo (SELECT ... FOR UPDATE)
    API->>DB: lock dos investidores e reserva de saldo ou ações
    API->>DB: grava a ordem com a sequência de chegada
    API->>ME: casar com o livro
    ME->>DB: negociações, saldos, carteiras e preço
    API-->>C: 201 com status e quantidade restante
    DB-->>WS: commit confirmado
    WS-->>C: MERCADO_ATUALIZADO para todos e ORDEM_ATUALIZADA para os donos
```

### 5.2. Reconexão

O Home Broker detecta a queda pelo fechamento do WebSocket e tenta reconectar com espera crescente, de 1 s a 15 s. Ao voltar, consulta `GET /api/conexoes/recuperacao` e substitui saldo, carteira e ordens pelo estado do banco. Detalhes em [tolerância a falhas](fault-tolerance.md).

## 6. Monólito modular ou microsserviços

O backend é um **monólito modular**. As partes (ordens, matching, agentes, sessões, tempo real e observabilidade) são separadas em pacotes e serviços, mas rodam num único processo com um único banco.

**Por que não microsserviços:**

- **Atomicidade.** Uma negociação altera ordens, saldos, carteiras e preço de uma vez. Num processo só, isso é uma transação local com lock do ativo. Em microsserviços, exigiria transação distribuída ou saga, e criaria janelas de inconsistência sobre dinheiro.
- **Ordem total por ativo.** A prioridade preço-tempo exige que as ordens de um ativo sejam processadas numa sequência única. O lock do ativo garante isso sem coordenação entre processos.
- **Escopo.** Para o tamanho do projeto e da equipe, operar vários serviços (descoberta, mensageria, rastreamento distribuído) aumentaria a complexidade sem ganho para os requisitos.

**O que já é distribuído:**

- clientes independentes conectados por rede;
- estado compartilhado no PostgreSQL, em contêiner próprio;
- sessões fora da memória (Spring Session JDBC), que sobrevivem a reinícios;
- comunicação assíncrona por WebSocket, com detecção de falhas e recuperação;
- três processos isolados em contêineres.

**Como evoluir para várias instâncias do backend:**

- sessões, dados e locks já ficam no banco e funcionam com várias instâncias;
- faltaria distribuir os eventos de tempo real entre as instâncias (por exemplo, Redis pub/sub) e mover o preço de referência dos agentes para o banco;
- o Nginx passaria a balancear as instâncias.

## 7. Tecnologias

Resumo em [decisões tecnológicas](technology-decisions.md).

## 8. Referências

- [Modelo de consistência](consistency-model.md)
- [Tolerância a falhas](fault-tolerance.md)
- [Modelo de dados](../03-database/der.md)
- [Especificação da API](../04-api/api-specification.md)
- [Regras de mercado](../01-business/market-rules.md)
