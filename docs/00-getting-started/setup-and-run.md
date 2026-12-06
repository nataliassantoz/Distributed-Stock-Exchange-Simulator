# Como executar o projeto

Este guia sobe o sistema completo do zero, prepara dados para a demonstração e roda os testes ([issue #54](https://github.com/nataliassantoz/Distributed-Stock-Exchange-Simulator/issues/54)).

## 1. Pré-requisitos

| Ferramenta | Versão | Para quê |
| --- | --- | --- |
| Docker com Docker Compose v2 | Docker Desktop recente | Subir banco, backend e Home Broker |
| Git | Qualquer | Clonar o repositório |
| Java | 21 | Só para rodar o backend fora do Docker ou os testes |
| Node.js | 22 | Só para desenvolver o Home Broker com recarga automática |

No Windows, use o **Git Bash** para os comandos abaixo.

## 2. Subir tudo com Docker (recomendado)

```bash
git clone https://github.com/nataliassantoz/Distributed-Stock-Exchange-Simulator.git
cd Distributed-Stock-Exchange-Simulator/backend
cp .env.example .env
```

Abra o `.env` e preencha `POSTGRES_PASSWORD` com uma senha de sua escolha. O arquivo não vai para o Git nem para as imagens.

```bash
docker compose --profile app up -d --build
docker compose --profile app ps
```

Na primeira vez, o build leva alguns minutos. Quando os três contêineres estiverem `healthy`, acesse **http://localhost:8081**.

| Contêiner | Endereço no host | Papel |
| --- | --- | --- |
| `frontend` (Nginx) | `http://localhost:8081` | Home Broker e proxy para o backend: a única porta que o navegador precisa |
| `backend` (Spring Boot) | `http://localhost:8080` | API REST, WebSocket, Matching Engine e agentes |
| `stock-exchange-postgres` | `localhost:5433` | PostgreSQL 17, com volume `postgres_data` |

As portas ficam presas a `127.0.0.1`. Para trocar, defina `APP_PORT` ou `FRONT_PORT` no `.env`.

## 3. Criar os ativos

As migrations criam as tabelas, mas não criam ativos. Em um banco novo, rode uma vez:

```bash
docker compose exec -T postgres psql -U stock_user -d stock_exchange < scripts/dados-demonstracao.sql
```

O script cria TEC3, ENE3 e FIN3 (os ativos de [Ativos e investidores](../01-business/assets-and-investors.md)). Pode ser rodado de novo sem duplicar nada.

## 4. Usar o Home Broker

1. Acesse `http://localhost:8081`, clique em **Registrar** e crie a conta.
2. Faça login.

| Tela | O que mostra |
| --- | --- |
| Menu principal | Saldo, patrimônio, quantidade de ativos e de ordens, e cotações atuais com a variação desde a abertura |
| Mercado | Preço, variação desde a abertura e volume negociado de cada ativo; gráfico das últimas negociações reais com a quantidade de cada uma; livro de ofertas; envio rápido de ordens; sala do mercado com quem está presente e o botão **Sair da sala** / **Entrar na sala** |
| Enviar ordem | Formulário completo de compra ou venda, com o saldo e as ações disponíveis |
| Carteira | Saldo em caixa, reservado e disponível; lucro/prejuízo total; posições com quantidade, reserva, preço médio, preço atual, valor total e lucro/prejuízo em R$ e % |
| Minhas ordens | Ordens com status, cancelamento e rastreamento do ciclo de vida |
| Agentes e Eventos | Iniciar ou parar os agentes, ver as decisões deles e disparar eventos econômicos |
| Monitor do Sistema | Ordens, latências, negociações, conexões, recursos do servidor e bloqueios de segurança |

Em qualquer tela chegam notificações em tempo real: ordem executada, ordem recusada (com o motivo, em todas as abas do investidor), evento econômico e entrada ou saída de outro investidor da sala do mercado. Quem sai da sala para de receber o tempo real até entrar de novo; ao voltar, o Home Broker recupera saldo, carteira e ordens do banco.

## 5. Preparar investidores para a demonstração

Uma conta nova começa com saldo zero e sem ações. Depois de cadastrá-la, rode o mesmo script informando o e-mail:

```bash
docker compose exec -T postgres psql -U stock_user -d stock_exchange \
  -v email=investidor@example.com -v saldo=10000 -v acoes=50 \
  < scripts/dados-demonstracao.sql
```

- **Saldo.** O investidor passa a ter pelo menos R$ 10.000 em caixa.
- **Ações.** Recebe 50 ações de cada ativo que ainda não tenha, desde que o ativo tenha ações livres (a soma das posições nunca passa da quantidade total).
- **Teste com duas pessoas.** Use dois perfis de navegador, por exemplo uma janela normal e uma anônima, cada um com seu investidor.

## 6. Agentes e eventos

Na tela **Agentes e Eventos**:

1. Clique em **Iniciar** no Agente Conservador e no Agente Agressivo. Eles passam a enviar e cancelar ordens sozinhos, a cada 8 s e 4 s.
2. Para ver o mercado reagir, dispare um evento de queda (por exemplo, 10% em TEC3).

Na primeira vez, cada agente recebe R$ 10.000 e 200 ações de cada ativo (se houver ações livres). O funcionamento está em [Agentes e eventos econômicos](../04-trading/agentes-e-eventos.md).

## 7. Parar, reiniciar e limpar

```bash
docker compose --profile app stop
docker compose --profile app start
docker compose --profile app down
docker compose --profile app down -v
```

| Comando | Efeito |
| --- | --- |
| `stop` | Para os contêineres; nada se perde |
| `start` | Volta de onde parou: sessões, ordens pendentes e agentes em execução são retomados |
| `down` | Remove os contêineres e mantém o volume do banco |
| `down -v` | **Apaga também o banco.** Depois, repita a seção 3 |

## 8. Modo de desenvolvimento

Para editar o front com recarga automática, deixe banco e backend no Docker e rode o Vite:

```bash
cd frontend/homebroker
npm install
npm run dev
```

Acesse `http://localhost:5173`. O Vite encaminha `/api`, `/ordens`, `/mercado` e `/ws` para `localhost:8080`, do mesmo jeito que o Nginx.

Para rodar o backend fora do Docker, por exemplo na IDE:

```bash
cd backend
docker compose up -d --wait postgres
set -a; source .env; set +a
./mvnw spring-boot:run
```

## 9. Testes

```bash
cd backend
./mvnw test
./mvnw test -Dtest=SegurancaTest
./mvnw clean verify -Pintegration
```

| Comando | O que roda |
| --- | --- |
| `./mvnw test` | Toda a suíte com H2 em memória e as migrations reais; não precisa de Docker |
| `./mvnw test -Dtest=SegurancaTest` | Uma classe só |
| `./mvnw clean verify -Pintegration` | Testes de infraestrutura no PostgreSQL. Exige o banco no ar e as variáveis do `.env` exportadas |

O teste de carga e as demonstrações manuais estão no [relatório de testes](../05-tests/README.md).

## 10. Problemas comuns

| Sintoma | Causa e solução |
| --- | --- |
| `POSTGRES_PASSWORD` vazio no `docker compose` | O `.env` não foi criado ou está sem senha (seção 2) |
| Porta 8080, 8081 ou 5433 ocupada | Defina `APP_PORT`, `FRONT_PORT` ou pare o serviço que usa a porta |
| Tela de mercado vazia | Não há ativos. Rode o script da seção 3 |
| "Saldo disponível insuficiente" ao comprar | A conta começa com saldo zero. Rode o script da seção 5 |
| 429 no login | 5 senhas erradas seguidas bloqueiam o e-mail por 5 min |
| Faixa "Conexão com o servidor perdida" | O backend está fora do ar. O Home Broker reconecta sozinho quando ele volta |
| Logs do backend | `docker compose logs -f backend`. Os logs são JSON; filtre por `"mercado.ordens"` ou `"mercado.seguranca"` |
