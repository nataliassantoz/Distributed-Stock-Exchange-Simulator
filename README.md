
# Distributed Stock Exchange Simulator

Simulador de uma bolsa de valores distribuída, desenvolvido como projeto da disciplina de **Sistemas Distribuídos** da UFS.

Vários investidores, humanos e agentes automatizados, se conectam ao mesmo tempo, enviam ordens de compra e venda e veem o mercado mudar em tempo real. As ordens são casadas por um Matching Engine com prioridade preço-tempo, e o estado sobrevive a quedas de rede e a reinícios do servidor.

**Autores:** Natália Silva Santos ([@nataliassantoz](https://github.com/nataliassantoz)) e Gustavo Santos ([@Gusta-Santos](https://github.com/Gusta-Santos)).

---

# 📌 Sobre o Projeto

O sistema implementa:

- **Investidores e sessões.** Cadastro, login com sessão persistente e vários clientes simultâneos.
- **Mercado.**
  - Ativos, saldo e carteira, com reservas de dinheiro e de ações.
  - Ordens limitadas de compra e venda, com cancelamento.
  - Livro de ofertas por ativo, com as melhores ofertas de compra e venda.
  - Matching Engine com execução total ou parcial pelo preço da oferta que já estava no livro.
- **Tempo real.** Preço, livro, ordens e eventos chegam por WebSocket.
- **Persistência.** Todo o estado fica no PostgreSQL.
- **Simulação.** Agentes automatizados (Conservador e Agressivo) e eventos econômicos que mudam o comportamento deles.
- **Falhas.** Detecção de desconexão, reconexão automática, recuperação de estado e envio de ordem sem duplicar.
- **Segurança.** Cada investidor só acessa o que é seu, com CSRF, limite de tentativas de login e auditoria.
- **Observabilidade.** Logs estruturados por ordem, rastreamento do ciclo de vida, métricas e Monitor do Sistema.
- **Testes.** Funcionais, de concorrência e de carga.
- **Contêineres.** Banco, backend e Home Broker em Docker.

---

## 🚀 Executando o Projeto

```bash
cd backend
cp .env.example .env
docker compose --profile app up -d --build
docker compose exec -T postgres psql -U stock_user -d stock_exchange < scripts/dados-demonstracao.sql
```

Antes do `up`, defina `POSTGRES_PASSWORD` no `.env`. A última linha cria os ativos de exemplo. Depois, acesse **http://localhost:8081**.

👉 [Guia completo de execução](docs/00-getting-started/setup-and-run.md): pré-requisitos, saldo para a demonstração, modo de desenvolvimento, testes e problemas comuns.

---

# 🏗️ Arquitetura em resumo

```text
Navegadores ──HTTP/WebSocket──▶ Nginx + Home Broker (Vue) ──proxy──▶ Spring Boot ──JDBC──▶ PostgreSQL
                                         :8081                         :8080                  :5433
```

| Camada | Tecnologias |
| --- | --- |
| Home Broker | Vue 3, Vue Router, Pinia, Axios, Vite, Tailwind CSS, servido por Nginx |
| Backend | Java 21, Spring Boot 4.1 (Web, WebSocket, Security, Data JPA, Actuator), Spring Session JDBC, Micrometer |
| Dados | PostgreSQL 17 com Flyway |
| Infraestrutura | Docker e Docker Compose |

- **Monólito modular.** O backend roda num processo só, para que cada negociação seja uma transação atômica, serializada por ativo.
- **Partes distribuídas.**
  - Clientes independentes na rede.
  - Estado compartilhado num banco em contêiner próprio.
  - Sessões persistentes.
  - Comunicação assíncrona com detecção de falhas.

A justificativa está em [Arquitetura](docs/02-architecture/architecture-diagram.md#6-monólito-modular-ou-microsserviços).

---

# 🧭 Como Navegar no Projeto

### 1. Entenda o planejamento

Os **Milestones** mostram a evolução planejada do projeto.

👉 https://github.com/nataliassantoz/Distributed-Stock-Exchange-Simulator/milestones

### 2. Consulte as atividades

As **Issues** descrevem cada tarefa necessária para concluir os milestones.

👉 https://github.com/nataliassantoz/Distributed-Stock-Exchange-Simulator/issues

### 3. Acompanhe o desenvolvimento

O **GitHub Project Board** mostra quais atividades estão pendentes, em andamento, em revisão ou concluídas.

👉 https://github.com/users/nataliassantoz/projects/2/views/1?layout_template=board

### 4. Explore a implementação

```text
backend/                Spring Boot: API, WebSocket, Matching Engine, agentes (README próprio)
├── bruno/              Coleção Bruno com as requisições da API
├── scripts/            Dados de demonstração
└── docker-compose.yml  Banco, backend e Home Broker
frontend/homebroker/    Home Broker em Vue (README próprio)
docs/                   Documentação técnica
```

### 5. Consulte a documentação

Veja a seção [📚 Estrutura da Documentação](#-estrutura-da-documentação).

---

# 📊 Organização do Projeto

O projeto usa os recursos do GitHub para manter a rastreabilidade entre planejamento, implementação e validação.

```text
Projeto
│
├── 📅 Milestones
│   └── Planejamento das entregas
│
├── 📋 Issues
│   └── Atividades detalhadas
│
├── 📊 Project Board
│   └── Fluxo de execução
│
├── 💻 Código-fonte
│   ├── Backend
│   └── Frontend
│
├── 🧪 Testes
│
└── 📚 Documentação
```

---

# 📅 Roadmap do Projeto

As entregas estão organizadas em milestones semanais.

| Semana | Milestone | Objetivo |
|----------|----------|----------|
| 1 | Planejamento e Arquitetura | Definição do problema, requisitos e arquitetura inicial |
| 2 | Arquitetura e Modelagem de Dados | Modelagem arquitetural e banco de dados |
| 3 | Fundação do Backend | Estrutura inicial do servidor |
| 4 | Conexão Múltipla e Ordens Básicas | Comunicação entre clientes e envio de ordens |
| 5 | Home Broker Simples | Interface inicial do investidor |
| 6 | Consolidação da Primeira Entrega | Revisão e validação da entrega parcial |
| 7 | Livro de Ofertas | Implementação do Order Book |
| 8 | Matching Engine e Negociações | Processamento automático das negociações |
| 9 | Persistência e Tempo Real | Persistência dos dados e atualização dos clientes |
| 10 | Tolerância a Falhas e Recuperação | Reconexão e recuperação de estado |
| 11 | Segurança, Observabilidade e Testes | Segurança, logs, concorrência e carga |
| 12 | Consolidação e Entrega Final | Revisão, documentação e entrega final |

---

# 📋 Issues

Todas as atividades são rastreadas pelas **Issues do GitHub**. Cada issue tem:

- Objetivo
- Contexto
- Escopo
- Critérios de aceite
- Estratégia de teste
- Artefatos esperados
- Evidências de conclusão

---

# 📊 Project Board

O gerenciamento operacional do projeto é feito pelo GitHub Project.

👉 https://github.com/users/nataliassantoz/projects/2/views/1?layout_template=board

Fluxo de trabalho:

```text
Tasks
  ↓
Ready to Start
  ↓
Implementation
  ↓
Review
  ↓
Done
```

<img width="1915" height="442" alt="image" src="https://github.com/user-attachments/assets/a41277c9-024d-43e9-915f-0f7820199b48" />

## Significado das colunas

| Coluna | Descrição |
|----------|----------|
| Tasks | Atividades planejadas |
| Ready to Start | Atividades prontas para desenvolvimento |
| Implementation | Atividades em execução |
| Review | Atividades aguardando validação |
| Done | Atividades concluídas |

O Board mostra o andamento diário do projeto; os Milestones, o planejamento de alto nível.

---

# 📚 Estrutura da Documentação

```text
docs/
├── 00-getting-started/
│   └── setup-and-run.md          Como executar, preparar dados e rodar os testes
├── 01-business/
│   ├── market-rules.md           Regras do mercado
│   └── assets-and-investors.md   Ativos e perfis de investidores
├── 02-architecture/
│   ├── architecture-diagram.md   Componentes, contêineres, protocolos e fluxos
│   ├── technology-decisions.md   Tecnologias e motivos
│   ├── consistency-model.md      Transações, locks, idempotência e eventos após o commit
│   └── fault-tolerance.md        Desconexão, reconexão, reinício e recuperação
├── 03-database/
│   └── der.md                    Modelo de dados (migrations V1 a V11)
├── 04-api/
│   └── api-specification.md      Rotas REST e mensagens WebSocket
├── 04-trading/
│   ├── order-book.md             Livro de ofertas
│   ├── matching-engine.md        Regras de execução
│   └── agentes-e-eventos.md      Agentes automatizados e propagação de eventos econômicos
└── 05-tests/
    ├── README.md                 Relatório consolidado de testes
    ├── multi-client-test.md      R1 e R5: dois clientes
    ├── order-book-validation.md  R6: livro de ofertas
    ├── demonstracao-falha.md     R11: falha e recuperação
    ├── concorrencia-e-carga.md   R12: concorrência e carga
    ├── observabilidade.md        R13: logs e rastreamento
    └── seguranca-e-conteineres.md  R14 e R15: segurança e Docker
```

---

# 🔄 Fluxo de Desenvolvimento

Cada funcionalidade segue o ciclo:

```text
Requisito
    ↓
Milestone
    ↓
Issue
    ↓
Implementação
    ↓
Review
    ↓
Teste
    ↓
Evidência
    ↓
Conclusão
```

Esse fluxo garante rastreabilidade completa entre os requisitos e os artefatos produzidos.

---

# 📈 Status do Projeto

| Milestone | Status |
|------------|----------|
| Semana 1 — Planejamento e Arquitetura | ✅ Concluído |
| Semana 2 — Arquitetura e Modelagem de Dados | ✅ Concluído |
| Semana 3 — Fundação do Backend | ✅ Concluído |
| Semana 4 — Conexão Múltipla e Ordens Básicas | ✅ Concluído |
| Semana 5 — Home Broker Simples | ✅ Concluído |
| Semana 6 — Consolidação da Primeira Entrega | ✅ Concluído |
| Semana 7 — Livro de Ofertas | ✅ Concluído |
| Semana 8 — Matching Engine e Negociações | ✅ Concluído |
| Semana 9 — Persistência e Tempo Real | ✅ Concluído |
| Semana 10 — Tolerância a Falhas e Recuperação | ✅ Concluído |
| Semana 11 — Segurança, Observabilidade e Testes | ✅ Concluído |
| Semana 12 — Consolidação e Entrega Final | 🟡 Em andamento |

> O acompanhamento detalhado fica nos Milestones e no Project Board.

---

# 🔗 Links Importantes

| Recurso | Link |
|----------|----------|
| Repositório | https://github.com/nataliassantoz/Distributed-Stock-Exchange-Simulator |
| Milestones | https://github.com/nataliassantoz/Distributed-Stock-Exchange-Simulator/milestones |
| Issues | https://github.com/nataliassantoz/Distributed-Stock-Exchange-Simulator/issues |
| Project Board | https://github.com/users/nataliassantoz/projects/2/views/1?layout_template=board |

---

# 🧩 Conceitos de Sistemas Distribuídos

| Conceito | Onde aparece no projeto |
| --- | --- |
| Comunicação entre processos | REST (pedido-resposta) e WebSocket (avisos do servidor) entre navegadores, Nginx, backend e banco |
| Múltiplos clientes simultâneos | Sessões independentes por navegador; contagem de investidores conectados |
| Concorrência e sincronização | Lock pessimista por ativo e por investidor, em ordem fixa para evitar deadlock |
| Consistência de estado | Transação única por negociação; constraints no banco; eventos só depois do commit |
| Persistência | PostgreSQL como fonte oficial, inclusive das sessões |
| Comunicação em tempo real | WebSocket com mensagens de mercado, ordens, eventos e conexões |
| Tolerância a falhas | Heartbeat, registro do motivo da desconexão, reconexão com espera crescente e desligamento gracioso |
| Recuperação de estado | `GET /api/conexoes/recuperacao` em `REPEATABLE_READ`; idempotência no envio de ordens |
| Observabilidade | `correlacaoId`, `rastreio` por ordem, logs JSON, métricas e Monitor do Sistema |
| Segurança | Dono vem da sessão, 404 para recurso alheio, CSRF, cookie `HttpOnly`, limite de login e auditoria |
| Testes de concorrência e carga | `ConcorrenciaTest` e `CargaTest` com 5, 20, 50, 100 e 200 participantes |

---

# 🎯 Fluxo Completo

O sistema representa o fluxo completo de negociação de uma bolsa de valores distribuída:

```text
Investidor
    ↓
Home Broker
    ↓
API
    ↓
Order Book
    ↓
Matching Engine
    ↓
Negociação
    ↓
Atualização de Saldo e Carteira
    ↓
Persistência
    ↓
Atualização em Tempo Real
    ↓
Múltiplos Clientes
```

# 📋 Matriz de Rastreabilidade dos Requisitos

Relação entre os requisitos, os milestones, as issues de implementação, os artefatos produzidos e as evidências de validação. O detalhamento dos testes está no [relatório de testes](docs/05-tests/README.md).

| ID | Requisito | Descrição | Milestone | Issue(s) | Artefato(s) | Teste(s) e evidência(s) | Status |
|----|-----------|------------|------------|------------|------------|------------|------------|
| R1 | Múltiplos clientes | Pelo menos dois investidores devem poder operar simultaneamente. | M4 | #15, #16 | `SessionController`, `SessionServiceImpl`, `InvestidoresController` | `SessionTest`, `SincronizacaoClientesTest`, [multi-client-test.md](docs/05-tests/multi-client-test.md) (#18) | ✅ |
| R2 | Autenticação | Cada investidor deve possuir uma sessão identificável. | M3 | #11 | `AutenticacaoController`, `AutenticacaoService`, Spring Session JDBC | `AutenticacaoTest`, `SessionServiceImplTest` | ✅ |
| R3 | Home Broker | Investidor deve interagir através de uma interface web. | M5 | #19 | `frontend/homebroker` | `IndicadoresHomeBrokerTest`, `SalaMercadoTest`, roteiros manuais em [docs/05-tests](docs/05-tests/README.md) (#23) | ✅ |
| R4 | Consulta de ativos | Investidor deve poder consultar os ativos negociáveis e seus preços. | M3/M5 | #12, #14 | `AtivosController`, `AtivosService` | `AtivosTest`, `AtivosBuscaTest`, `IndicadoresHomeBrokerTest` | ✅ |
| R5 | Envio de ordens | Investidores devem registrar ordens de compra e venda. | M4/M5 | #17, #21 | `OrdensController`, `OrdensServiceImpl`, `Ordem` | `OrdemTest`, `OrdensTest`, [multi-client-test.md](docs/05-tests/multi-client-test.md) | ✅ |
| R6 | Livro de Ofertas | Sistema deve organizar ordens pendentes por ativo, mantendo separadas as ofertas de compra e venda. | M7 | #29, #30, #31 | `OrderBookController`, `OrderBookService` | `OrderBookTest`, [order-book-validation.md](docs/05-tests/order-book-validation.md) (#32) | ✅ |
| R7 | Matching Engine | Sistema deve identificar e executar automaticamente ordens de compra e venda compatíveis. | M8 | #33, #34, #35, #36, #37 | `MatchingEngine`, `Negociacao`, liquidação em `OrdensServiceImpl` | `MatchingEngineTest`, `LiquidacaoNegociacaoTest` (#38) | ✅ |
| R8 | Atualização em tempo real | Clientes conectados devem receber automaticamente as alterações do mercado sem recarregar a interface. | M9 | #41, #42 | `MercadoWebSocketHandler`, `SalaController`, `mercadoTempoReal.js` | `MercadoWebSocketTest`, `SincronizacaoClientesTest` (#42), `SalaMercadoTest` | ✅ |
| R9 | Persistência | Dados relevantes do sistema devem permanecer disponíveis após a reinicialização da aplicação. | M9 | #39, #40 | Repositórios JPA, migrations Flyway V1 a V11, PostgreSQL | `PersistenciaReinicioTest` | ✅ |
| R10 | Eventos simulados | O sistema deve suportar agentes automatizados e eventos econômicos capazes de alterar o comportamento do mercado. | M10 | #43, #44, #45 | `AgentesServiceImpl`, `EstrategiaConservadora`, `EstrategiaAgressiva`, `EventosEconomicosServiceImpl` | `EstrategiasAgentesTest`, `AgentesTest`, `AgendamentoAgentesTest`, [agentes-e-eventos.md](docs/04-trading/agentes-e-eventos.md) | ✅ |
| R11 | Recuperação de falhas | O sistema deve detectar desconexões, permitir reconexão e recuperar o estado do investidor. | M10/M11 | #46, #47, #52 | `ConexoesServiceImpl`, heartbeat do WebSocket, `Idempotency-Key`, `StatusConexao.vue` | `RecuperacaoFalhasTest`, [demonstracao-falha.md](docs/05-tests/demonstracao-falha.md) | ✅ |
| R12 | Testes de carga | Sistema deve ser validado sob múltiplos usuários/agentes simultâneos. | M11 | #50, #51 | `ConcorrenciaTest`, `CargaTest` | [concorrencia-e-carga.md](docs/05-tests/concorrencia-e-carga.md) | ✅ |
| R13 | Observabilidade | Operações do sistema devem ser rastreáveis através de logs estruturados por ordem. | M11 | #49 | `CorrelacaoFilter`, `RastroOrdem`, `MetricasMercado`, Monitor do Sistema | `ObservabilidadeTest`, [observabilidade.md](docs/05-tests/observabilidade.md) | ✅ |
| R14 | Segurança | Usuários não devem acessar ou alterar recursos pertencentes a outros investidores. | M11 | #48 | `SecurityConfiguration`, `ProtecaoLogin`, `AuditoriaSeguranca` | `SegurancaTest`, [seguranca-e-conteineres.md](docs/05-tests/seguranca-e-conteineres.md) | ✅ |
| R15 | Contêineres | Os componentes necessários à execução do sistema devem ser disponibilizados em contêineres. | M3 | #9 | `backend/Dockerfile`, `frontend/homebroker/Dockerfile`, `docker-compose.yml` | Teste de inicialização em [seguranca-e-conteineres.md](docs/05-tests/seguranca-e-conteineres.md) | ✅ |

## 📊 Legenda de Status

| Status | Significado |
|----------|----------|
| ⬜ | Não iniciado |
| 🟡 | Em desenvolvimento |
| 🔵 | Em validação |
| ✅ | Concluído |
| ❌ | Não atendido |

## ⚠️ Limitações conhecidas

- **Instância única.** O WebSocket, a sala do mercado e o preço de referência dos agentes ficam na memória do backend. Para várias instâncias, os eventos precisariam ser distribuídos, por exemplo com Redis pub/sub.
- **Carga.** Medida até 200 participantes simultâneos em um servidor e um ativo; não é um estudo de capacidade máxima. Os resultados estão em [concorrencia-e-carga.md](docs/05-tests/concorrencia-e-carga.md).

## 🔄 Fluxo de Rastreabilidade

Cada requisito tem rastreabilidade completa ao longo do projeto.

```text
Requisito
    ↓
Milestone
    ↓
Issue
    ↓
Implementação
    ↓
Teste
    ↓
Evidência
    ↓
Conclusão
```

### Exemplo

```text
R6 — Livro de Ofertas
    ↓
Milestone 7
    ↓
Issues #29 #30 #31
    ↓
OrderBookService
    ↓
order-book.md
    ↓
OrderBookTest + order-book-validation.md
    ↓
Conclusão
```
