# Backend

API REST, WebSocket, Matching Engine e agentes do simulador, em Spring Boot 4.1 com Java 21.

Para subir o sistema completo (banco, backend e Home Broker), siga o [guia de execução](../docs/00-getting-started/setup-and-run.md). Este arquivo trata só do backend.

## Estrutura

```text
src/main/java/.../distributedstockexchangesimulator
├── api/          Controllers REST, DTOs, WebSocket e tratamento global de erros
├── core/         Configuração (segurança, WebSocket), enums, observabilidade e auditoria de segurança
└── domain/       Entidades, repositórios e serviços (ordens, matching, agentes, eventos, sessões…)
src/main/resources
├── application.yml
└── db/migration/ Migrations Flyway V1 a V10
src/test/java/    71 testes automatizados (23 classes)
bruno/            Coleção Bruno com as requisições da API
scripts/          Dados de demonstração (ativos e saldo de investidores)
```

## Executar

Com Docker, a partir desta pasta:

```bash
cp .env.example .env
docker compose --profile app up -d --build
```

Antes do `up`, preencha `POSTGRES_PASSWORD` no `.env`.

Fora do Docker, por exemplo na IDE, com o banco no Docker:

```bash
docker compose up -d --wait postgres
set -a; source .env; set +a
./mvnw spring-boot:run
```

No Windows, sem Git Bash, use `mvnw.cmd` e defina `POSTGRES_PASSWORD` no ambiente.

## Configuração

| Variável | Padrão | Uso |
| --- | --- | --- |
| `POSTGRES_PASSWORD` | obrigatória | Senha do banco. Alterar depois que o volume existe não muda a senha do banco |
| `DB_URL`, `DB_USER`, `DB_PASSWORD` | `localhost:5433/stock_exchange`, `stock_user`, `POSTGRES_PASSWORD` | Conexão JDBC |
| `APP_PORT` / `FRONT_PORT` | `8080` / `8081` | Portas publicadas em `127.0.0.1` |
| `LOG_FORMATO` | `logstash` | Formato dos logs no contêiner. Vazio volta ao texto simples |
| `LOG_ORDENS` | `INFO` | Nível do logger `mercado.ordens` |
| `SESSION_COOKIE_SECURE` | `false` | Use `true` atrás de HTTPS |

Parâmetros de negócio no `application.yml`:

- `seguranca.login.*`: tentativas, janela e bloqueio do login;
- `simulacao.agentes.*`: intervalos, capital e ações iniciais dos agentes;
- `mercado.tempo-real.heartbeat.*`: intervalo e tolerância do ping do WebSocket.

## Testes

```bash
./mvnw test
./mvnw test -Dtest=OrdensTest
./mvnw clean verify -Pintegration
```

- `./mvnw test` roda toda a suíte com H2 e as migrations reais, sem Docker.
- `-Pintegration` valida PostgreSQL, Flyway e health check com o banco do Docker. Exige as variáveis do `.env` exportadas.

O que cada classe cobre está no [relatório de testes](../docs/05-tests/README.md).

## Documentação

- [Especificação da API REST e do WebSocket](../docs/04-api/api-specification.md)
- [Coleção Bruno](bruno/README.md)
- [Arquitetura](../docs/02-architecture/architecture-diagram.md), [consistência](../docs/02-architecture/consistency-model.md) e [tolerância a falhas](../docs/02-architecture/fault-tolerance.md)
- [Modelo de dados](../docs/03-database/der.md)
- [Livro de ofertas](../docs/04-trading/order-book.md), [Matching Engine](../docs/04-trading/matching-engine.md) e [agentes e eventos](../docs/04-trading/agentes-e-eventos.md)
