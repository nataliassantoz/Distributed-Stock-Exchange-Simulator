# Decisões tecnológicas

**Versão:** 2.0, atualizada na entrega final (06/12/2026)
**Responsáveis:** Natália Silva Santos e Gustavo Santos

## 1. Objetivo

Registrar as tecnologias usadas no Distributed Stock Exchange Simulator e o motivo de cada escolha. A versão 1.0 (16/09/2026) definiu a base; esta versão inclui o que foi adotado durante a implementação.

## 2. Critérios

- **Requisitos.** Atender aos requisitos de Sistemas Distribuídos: concorrência, tempo real, persistência, falhas e segurança.
- **Equipe.** Tecnologias maduras, bem documentadas e conhecidas pela equipe.
- **Demonstração.** Sistema fácil de subir: um único `docker compose up`.

## 3. Resumo

| Camada | Tecnologia | Uso no projeto |
| --- | --- | --- |
| Linguagem | Java 21 (LTS) | Backend |
| Framework | Spring Boot 4.1 | Web MVC (REST), WebSocket, Data JPA, Security, Actuator e Validation |
| Build | Maven (wrapper incluído) | Build, testes (Surefire) e integração (Failsafe, perfil `integration`) |
| Banco | PostgreSQL 17 | Fonte oficial do estado; transações e locks de linha |
| ORM | Spring Data JPA + Hibernate | Entidades e repositórios; `PESSIMISTIC_WRITE` nos locks |
| Migrações | Flyway | V1 a V11; o Hibernate só valida o esquema |
| Sessões | Spring Session JDBC | Sessões no banco, que sobrevivem a reinícios |
| Segurança | Spring Security | Sessão por cookie, CSRF, BCrypt e controle de acesso |
| Tempo real | WebSocket (Spring) | Canal `/ws/mercado` com heartbeat |
| Observabilidade | Logs estruturados do Spring Boot (JSON no formato Logstash), Micrometer, Actuator | Logs por ordem, métricas e monitor |
| Documentação da API | Anotações OpenAPI (`@Operation`) e [especificação em Markdown](../04-api/api-specification.md) | Contrato das rotas |
| Testes | JUnit 5, Spring Boot Test, H2 (modo PostgreSQL) | 76 testes automatizados |
| Frontend | Vue 3, Vue Router, Pinia, Axios | Home Broker |
| Build do front | Vite 8 + Tailwind CSS 4 | Desenvolvimento com recarga e build de produção |
| Servidor web | Nginx (`nginx-unprivileged`) | Serve o front e faz proxy para o backend |
| Contêineres | Docker + Docker Compose | Banco, backend e front com healthchecks |
| Cliente de API | Bruno | Coleção de requisições em `backend/bruno` |

## 4. Decisões e motivos

| Decisão | Motivo | Alternativa descartada |
| --- | --- | --- |
| Monólito modular | Negociação atômica com transação local e ordem total por ativo com um lock ([arquitetura](architecture-diagram.md#6-monólito-modular-ou-microsserviços)) | Microsserviços: exigiriam sagas ou 2PC sobre dinheiro |
| PostgreSQL único, sem banco distribuído | Uma negociação precisa de ordem total por ativo e atomicidade sobre dinheiro; num nó só isso é uma transação local com lock de linha, e a carga medida (até 200 usuários) não satura o banco | Banco distribuído (CockroachDB, Cassandra): replicação e tolerância a falha do nó, mas com latência de consenso em cada negociação ou consistência eventual sobre saldo. A evolução prevista é replicação do PostgreSQL com failover ([tolerância a falhas](fault-tolerance.md)) |
| Lock pessimista por ativo | Mantém a fila preço-tempo justa sob disputa ([consistência](consistency-model.md)) | Lock otimista: falhas e reenvios mudariam a ordem de chegada |
| Livro de ofertas lido do banco | Nada a reconstruir depois de um reinício; uma única fonte de verdade | Livro só em memória: rápido, mas perderia o estado na queda |
| Sessão por cookie no banco | Cookie `HttpOnly` não é lido por JavaScript, e a sessão sobrevive a reinícios | JWT no `localStorage`: exposto a XSS e difícil de revogar |
| WebSocket puro com JSON | Poucos tipos de mensagem; sem dependência de broker | STOMP com broker externo: mais peças para operar |
| Eventos após o commit | O cliente nunca vê uma alteração que depois foi desfeita | Publicar durante a transação |
| Nginx como origem única | Sem CORS; cookie `SameSite=Strict`; cabeçalhos de segurança num só lugar | Expor backend e front em portas separadas |
| H2 nos testes | Suíte rápida, sem precisar de Docker | Testcontainers: mais fiel, porém mais lento; a integração com PostgreSQL fica no perfil `integration` |

## 5. Visão geral

```text
Navegador ──HTTP/WebSocket──▶ Nginx (Home Broker Vue) ──proxy──▶ Spring Boot ──JDBC──▶ PostgreSQL
                                    :8081                          :8080                 :5433
```

Diagramas completos em [arquitetura](architecture-diagram.md).
