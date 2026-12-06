# Especificação da API REST e do WebSocket

## 1. Objetivo e escopo

Este documento descreve o contrato entre o backend e os clientes: o Home Broker, os agentes e ferramentas como o Bruno e o curl. Ele atende à [issue #13 (DOC-003)](https://github.com/nataliassantoz/Distributed-Stock-Exchange-Simulator/issues/13).

Cobre todas as rotas implementadas:

- autenticação e sessões;
- ativos, livro de ofertas e negociações;
- ordens;
- saldo e carteira;
- conexões e recuperação de estado;
- simulação (agentes e eventos econômicos);
- monitoramento;
- canal WebSocket de tempo real.

A referência é o código. Os controllers ficam em `backend/src/main/java/.../api/controller` e têm anotações OpenAPI (`@Operation`) com o resumo de cada rota.

## 2. Convenções

- **Origem.** Em desenvolvimento, o backend responde em `http://localhost:8080`. Com Docker, use `http://localhost:8081`: o Nginx do Home Broker encaminha `/api`, `/ordens`, `/mercado` e `/ws` para o backend, e o navegador fala com uma origem só.
- **Prefixos.** A maior parte das rotas usa `/api`. Ordens ficam em `/ordens` e dados do investidor em `/mercado/investidores`.
- **Formato.**
  - Corpo e resposta em `application/json`.
  - Preços são números JSON em reais (`BigDecimal`, duas casas decimais).
  - Datas seguem ISO-8601 em UTC (`Instant`).
- **JSON estrito.**
  - Campos desconhecidos no corpo são recusados com 400 e a mensagem "O campo '…' não é aceito nesta operação".
  - Isso impede enviar `investidor`, `usuario`, `saldoCaixa` ou `status` para agir em nome de outra pessoa.
- **Dono vem da sessão.** Nenhuma rota recebe o id do investidor. Saldo, carteira, ordens e conexões são sempre do usuário autenticado.
- **Correlação.**
  - Toda resposta traz o cabeçalho `X-Correlation-Id`.
  - O cliente pode enviar o seu: até 64 caracteres entre letras, números, `_` e `-`. Se não enviar, o servidor gera um.
  - O mesmo id aparece nos logs estruturados da requisição.

### 2.1. Envelope de resposta `ApiResult<T>`

| Campo | Tipo | Significado |
| --- | --- | --- |
| `cdRetorno` | integer | Igual ao status HTTP |
| `msgTecnica` | string ou null | Reservado; hoje é `null` |
| `msgUsuario` | string | Mensagem para o usuário (sucesso: "Operação realizada com sucesso") |
| `dados` | objeto, lista ou null | Resultado da operação ou detalhes do erro |

`/actuator/health` é a exceção: mantém o formato do Spring Boot Actuator (`{"status":"UP"}`).

### 2.2. Erros

```json
{
  "cdRetorno": 409,
  "msgTecnica": null,
  "msgUsuario": "Saldo disponível insuficiente para a compra",
  "dados": null
}
```

| Status | Situação |
| --- | --- |
| `400` | Campos inválidos (`dados.erros` traz uma mensagem por campo), JSON malformado, campo não permitido ou `Idempotency-Key` inválida |
| `401` | Sem sessão, sessão expirada ou credenciais inválidas no login |
| `403` | Token CSRF ausente ou inválido em `POST`, `PUT`, `PATCH` ou `DELETE` |
| `404` | Recurso inexistente ou que pertence a outro investidor. A resposta é a mesma nos dois casos, para não revelar ids alheios |
| `405` | Método não suportado (por exemplo, `PATCH` no saldo) |
| `409` | Regra de negócio violada: saldo ou ações insuficientes, ordem que não está mais aberta, e-mail já cadastrado ou chave de envio reutilizada com outro conteúdo |
| `429` | Login bloqueado após 5 senhas erradas seguidas em 15 min. O cabeçalho `Retry-After` indica os segundos restantes |
| `500` | Erro inesperado. A resposta não expõe stack trace nem nomes de classes |

Toda recusa de segurança (404 por dono, 400 por campo forjado, 403 por CSRF, 401 e 429 no login) é registrada no logger `mercado.seguranca`.

### 2.3. Sessão e CSRF

1. `GET /api/auth/csrf` devolve o token e o nome do cabeçalho (`X-CSRF-TOKEN`).
2. Toda requisição que altera estado envia esse cabeçalho, junto com os cookies.
3. O login troca o id da sessão e devolve o cookie `SESSION`. Ele é `HttpOnly` e `SameSite=Strict`, e fica guardado no PostgreSQL pelo Spring Session JDBC.
4. A sessão expira após 30 min de inatividade e sobrevive a reinícios do backend.
5. Depois do login, peça o CSRF de novo antes do próximo `POST` ou `DELETE`.

O id real da sessão nunca aparece no JSON. Login e `/api/sessoes` devolvem só um identificador público: os 16 primeiros caracteres do SHA-256 do id.

## 3. Resumo das rotas

| Método | Rota | Sessão | CSRF | Sucesso | Seção |
| --- | --- | --- | --- | --- | --- |
| GET | `/api/auth/csrf` | Não | Não | 200 | [4.1](#41-autenticação) |
| POST | `/api/auth/cadastro` | Não | Sim | 201 | [4.1](#41-autenticação) |
| POST | `/api/auth/login` | Não | Sim | 200 | [4.1](#41-autenticação) |
| GET | `/api/auth/me` | Sim | Não | 200 | [4.1](#41-autenticação) |
| POST | `/api/auth/logout` | Sim | Sim | 200 | [4.1](#41-autenticação) |
| GET | `/api/sessoes/atual` | Sim | Não | 200 | [4.2](#42-sessões-e-investidores-conectados) |
| GET | `/api/sessoes` | Sim | Não | 200 | [4.2](#42-sessões-e-investidores-conectados) |
| GET | `/mercado/investidores` | Sim | Não | 200 | [4.2](#42-sessões-e-investidores-conectados) |
| GET | `/api/sala` | Sim | Não | 200 | [4.2](#42-sessões-e-investidores-conectados) |
| GET | `/api/ativos` | Sim | Não | 200 | [4.3](#43-ativos-livro-de-ofertas-e-negociações) |
| GET | `/api/ativos/{ativoId}/livro-ofertas` | Sim | Não | 200 | [4.3](#43-ativos-livro-de-ofertas-e-negociações) |
| GET | `/api/ativos/{ativoId}/negociacoes` | Sim | Não | 200 | [4.3](#43-ativos-livro-de-ofertas-e-negociações) |
| POST | `/ordens` | Sim | Sim | 201 (ou 200 no reenvio) | [4.4](#44-ordens) |
| GET | `/ordens` | Sim | Não | 200 | [4.4](#44-ordens) |
| DELETE | `/ordens/{id}` | Sim | Sim | 200 | [4.4](#44-ordens) |
| GET | `/ordens/{id}/rastreamento` | Sim | Não | 200 | [4.4](#44-ordens) |
| GET | `/mercado/investidores/me/saldo` | Sim | Não | 200 | [4.5](#45-saldo-carteira-e-negociações-do-investidor) |
| GET | `/mercado/investidores/me/ativos` | Sim | Não | 200 | [4.5](#45-saldo-carteira-e-negociações-do-investidor) |
| GET | `/mercado/investidores/me/negociacoes` | Sim | Não | 200 | [4.5](#45-saldo-carteira-e-negociações-do-investidor) |
| GET | `/api/conexoes` | Sim | Não | 200 | [4.6](#46-conexões-e-recuperação-de-estado) |
| GET | `/api/conexoes/recuperacao` | Sim | Não | 200 | [4.6](#46-conexões-e-recuperação-de-estado) |
| GET | `/api/simulacao/agentes` | Sim | Não | 200 | [4.7](#47-simulação-agentes-e-eventos-econômicos) |
| POST | `/api/simulacao/agentes/{id}/iniciar` | Sim | Sim | 200 | [4.7](#47-simulação-agentes-e-eventos-econômicos) |
| POST | `/api/simulacao/agentes/{id}/parar` | Sim | Sim | 200 | [4.7](#47-simulação-agentes-e-eventos-econômicos) |
| GET | `/api/simulacao/atividades` | Sim | Não | 200 | [4.7](#47-simulação-agentes-e-eventos-econômicos) |
| POST | `/api/simulacao/eventos` | Sim | Sim | 201 | [4.7](#47-simulação-agentes-e-eventos-econômicos) |
| GET | `/api/simulacao/eventos` | Sim | Não | 200 | [4.7](#47-simulação-agentes-e-eventos-econômicos) |
| GET | `/api/simulacao/referencias` | Sim | Não | 200 | [4.7](#47-simulação-agentes-e-eventos-econômicos) |
| GET | `/api/monitoramento` | Sim | Não | 200 | [4.8](#48-monitoramento-e-saúde) |
| GET | `/actuator/health` | Não | Não | 200 ou 503 | [4.8](#48-monitoramento-e-saúde) |
| WS | `/ws/mercado` | Sim | Não | 101 | [5](#5-websocket-wsmercado) |

## 4. Rotas

### 4.1. Autenticação

**`GET /api/auth/csrf`**: devolve `{ "parameterName": "_csrf", "token": "…", "headerName": "X-CSRF-TOKEN" }`.

**`POST /api/auth/cadastro`**: cria um investidor humano (`HUMANO`) com carteira vazia e saldo zero. Tipo e saldo não são campos de entrada. Para preparar saldo e ações de demonstração, veja o [guia de execução](../00-getting-started/setup-and-run.md#5-preparar-investidores-para-a-demonstração).

```json
{ "nome": "Maria Silva", "email": "maria@example.com", "senha": "uma-senha-forte" }
```

| Campo | Regra |
| --- | --- |
| `nome` | Obrigatório, 3 a 150 caracteres sem contar espaços externos |
| `email` | Obrigatório, formato válido, até 254 caracteres, único. Guardado em minúsculas |
| `senha` | Obrigatória, 8 a 72 caracteres e até 72 bytes UTF-8. Guardada como hash BCrypt |

- Resposta 201: `{ "id", "nome", "email" }`.
- O cadastro não faz login.
- Erros: 400, 403 e 409 (e-mail já cadastrado).

**`POST /api/auth/login`**: `{ "email", "senha" }`.

- Resposta 200: `{ "idSessao": "<identificador público>", "usuario": { "id", "nome", "email" } }`, com o cookie `SESSION` renovado.
- Erros:
  - 401: credenciais inválidas;
  - 429: 5 senhas erradas seguidas para o mesmo e-mail em 15 min bloqueiam o login por 5 min;
  - 403: sem CSRF.

**`GET /api/auth/me`**: dados do usuário da sessão.

**`POST /api/auth/logout`**: invalida a sessão e apaga o cookie `SESSION`.

### 4.2. Sessões e investidores conectados

- **`GET /api/sessoes/atual`**: `{ "idSessao", "idUsuario", "dataHoraConexao", "status": "ATIVA" }` da sessão atual. Responde 404 se a sessão não estiver mais ativa.
- **`GET /api/sessoes`**: lista as sessões ativas do usuário autenticado, por exemplo duas abas ou dois navegadores.
- **`GET /mercado/investidores`**: investidores com sessão ativa: `{ "idUsuario", "nome", "dataHoraConexao", "quantidadeSessoes" }`.
- **`GET /api/sala`**: quem está na sala do mercado, isto é, com pelo menos um WebSocket aberto em `/ws/mercado`: `{ "presente", "quantidade", "participantes": [ { "investidorId", "nome", "entrouEm" } ] }`. `presente` diz se o próprio investidor está na sala; a lista vem em ordem de entrada. Entrar e sair da sala é abrir e fechar o WebSocket (seção 5).

### 4.3. Ativos, livro de ofertas e negociações

**`GET /api/ativos?nome=&codigo=`**: lista os ativos, em ordem de código.

- Os dois filtros são opcionais e buscam por trecho do texto, sem diferenciar maiúsculas.
- Com os dois filtros, o ativo precisa atender a ambos.
- `%` e `_` são tratados como texto.
- Cada item: `{ "id", "codigo", "nome", "precoAtual", "variacaoPercentual", "volumeQuantidade", "volumeFinanceiro", "negociacoes" }`. Sem resultado, a resposta é 200 com lista vazia.
- `variacaoPercentual = (precoAtual - precoInicial) / precoInicial x 100`, com duas casas: a variação desde a abertura da simulação.
- `volumeQuantidade`, `volumeFinanceiro` e `negociacoes` somam todas as negociações do ativo (ações, valor em R$ e número de negócios). Um ativo sem negócios tem os três zerados.

**`GET /api/ativos/{ativoId}/livro-ofertas`**: ofertas pendentes do ativo.

```json
{
  "ativo": 1,
  "compras": [ { "id": 31, "preco": 30.10, "quantidadeRestante": 5 } ],
  "vendas":  [ { "id": 35, "preco": 30.40, "quantidadeRestante": 3 } ],
  "bestBid": 30.10,
  "bestAsk": 30.40
}
```

- Compras vêm do maior para o menor preço; vendas, do menor para o maior.
- No empate de preço, vence a ordem que chegou primeiro.
- `bestBid` e `bestAsk` são as melhores ofertas, ou `null` se o lado estiver vazio.
- Responde 404 se o ativo não existir.

**`GET /api/ativos/{ativoId}/negociacoes`**: negociações mais recentes do ativo, da última para a primeira: `{ "id", "ativo", "codigoAtivo", "quantidade", "preco", "executadaEm" }`.

### 4.4. Ordens

**`POST /ordens`**: registra uma ordem limitada e executa na hora o que casar.

```http
POST /ordens
X-CSRF-TOKEN: <token>
Idempotency-Key: 8f1c2a7e-4d0b-4b3a-9e55-6a1f0c2d9b11
Content-Type: application/json

{ "ativo": 1, "tipo": "COMPRA", "quantidade": 10, "preco": 30.50 }
```

| Campo | Regra |
| --- | --- |
| `ativo` | Id positivo de um ativo existente |
| `tipo` | `COMPRA` ou `VENDA` |
| `quantidade` | Inteiro positivo, até 2.147.483.647 |
| `preco` | Pelo menos 0,01, com até duas casas decimais |

**`Idempotency-Key`** (opcional): de 8 a 64 caracteres entre letras, números, `_` e `-`.

- Se a mesma chave voltar com o mesmo conteúdo, a resposta é 200 com a ordem já registrada e a mensagem "Esta ordem já havia sido registrada. Nenhuma ordem duplicada foi criada.".
- A mesma chave com outro conteúdo recebe 409.

**O que acontece:**

1. O servidor reserva saldo (compra) ou ações (venda) do investidor.
2. A ordem recebe a sequência de chegada.
3. O Matching Engine procura contrapartes compatíveis.

**Resposta 201:**

```json
{
  "id": 52, "investidor": 1, "ativo": 1, "codigoAtivo": "PETR4", "tipo": "COMPRA",
  "quantidade": 10, "quantidadeRestante": 4, "preco": 30.50, "status": "PENDENTE",
  "dataHora": "2026-12-06T17:02:11.418Z", "rastreio": "ORD-3F9A0C51B27E4D10"
}
```

**Erros:**

- 400: validação ou campo não permitido;
- 404: ativo inexistente;
- 409: "Saldo disponível insuficiente para a compra" ou "Quantidade disponível insuficiente para a venda".

**`GET /ordens`**: ordens do investidor, das mais recentes para as mais antigas.

**`DELETE /ordens/{id}`**: cancela uma ordem `PENDENTE` do investidor e libera a reserva do que restou.

- Ordem inexistente ou de outro investidor: 404.
- Ordem já cancelada: 200 com a mesma ordem, sem liberar a reserva de novo.
- Ordem já executada: 409 "A ordem não está aberta para cancelamento".

**`GET /ordens/{id}/rastreamento`**: ciclo de vida da ordem.

- `{ "ordemId", "rastreio", "codigoAtivo", "tipo", "status", "origem", "etapas": [ { "momento", "etapa", "descricao", "correlacaoId", "detalhes" } ] }`.
- `origem` indica de onde vieram as etapas:
  - `eventos`: memória do servidor;
  - `banco`: reconstruídas pelo histórico no banco;
  - `misto`: as duas fontes.
- As etapas possíveis são `ORDER_RECEIVED`, `ORDER_DUPLICATE`, `ORDER_REJECTED`, `RESERVE_CREATED`, `ORDER_REGISTERED`, `MATCH_FOUND`, `TRADE_EXECUTED`, `ORDER_BOOKED`, `ORDER_PARTIALLY_FILLED`, `ORDER_FILLED`, `CANCEL_REQUESTED`, `RESERVE_RELEASED`, `ORDER_CANCELLED` e `CLIENTS_NOTIFIED`.
- Ordem de outro investidor: 404.

### 4.5. Saldo, carteira e negociações do investidor

- **`GET /mercado/investidores/me/saldo`**: `{ "saldoCaixa", "saldoReservado", "saldoDisponivel" }`, onde `saldoDisponivel = saldoCaixa - saldoReservado`.
- **`GET /mercado/investidores/me/ativos`**: posições da carteira: `{ "id", "codigo", "nome", "precoAtual", "quantidade", "quantidadeReservada", "precoMedio", "custoTotal", "valorAtual", "resultado", "resultadoPercentual" }`.
  - `precoMedio` é o custo médio ponderado das compras: a cada compra, `(precoMedio x quantidade + preço x comprada) / (quantidade + comprada)`. Vendas não mudam o preço médio; quando a posição zera, ele é apagado.
  - `custoTotal = precoMedio x quantidade`, `valorAtual = precoAtual x quantidade`, `resultado = valorAtual - custoTotal` (lucro se positivo, prejuízo se negativo) e `resultadoPercentual = resultado / custoTotal x 100`.
  - Posições recebidas sem compra, como as ações iniciais dadas pelo script de demonstração, usam o preço do ativo naquele momento como custo. Sem custo conhecido, `precoMedio`, `custoTotal`, `resultado` e `resultadoPercentual` vêm `null`.
- **`GET /mercado/investidores/me/negociacoes`**: negociações em que o investidor comprou ou vendeu: `{ "id", "ativo", "codigoAtivo", "lado", "ordem", "quantidade", "preco", "valor", "executadaEm" }`.

Não há rota que altere saldo ou carteira diretamente: eles só mudam por ordens e negociações. `PATCH` no saldo responde 405, e `/mercado/investidores/{outroId}/saldo` responde 404.

### 4.6. Conexões e recuperação de estado

**`GET /api/conexoes`**: histórico das conexões WebSocket do investidor.

- Cada item: `{ "id", "conectadaEm", "desconectadaEm", "ativa", "motivo", "descricaoMotivo", "codigoFechamento", "duracaoSegundos", "sessaoAtual" }`.
- Motivos possíveis: `ENCERRADA_PELO_CLIENTE`, `QUEDA_DE_REDE`, `SEM_RESPOSTA`, `SESSAO_INVALIDA`, `ERRO` e `REINICIO_SERVIDOR`.

**`GET /api/conexoes/recuperacao`**: estado oficial do investidor, lido do banco, para usar depois de uma reconexão:

```json
{
  "investidor": 1, "nome": "Maria Silva",
  "saldo": { "saldoCaixa": 1600.00, "saldoReservado": 600.00, "saldoDisponivel": 1000.00 },
  "carteira": [ { "id": 1, "codigo": "PETR4", "quantidade": 4, "quantidadeReservada": 0, "...": "..." } ],
  "ordensPendentes": [ { "id": 52, "quantidadeRestante": 6, "...": "..." } ],
  "ultimaDesconexao": { "motivo": "QUEDA_DE_REDE", "...": "..." },
  "negociacoesDesdeDesconexao": [ { "quantidade": 4, "preco": 100.00, "...": "..." } ],
  "recuperadoEm": "2026-12-05T18:20:03Z"
}
```

A leitura usa `REPEATABLE_READ`. Assim, saldo, carteira e ordens vêm do mesmo instante, mesmo com negociações acontecendo ao mesmo tempo.

### 4.7. Simulação: agentes e eventos econômicos

O funcionamento está explicado em [Agentes automatizados e eventos econômicos](../04-trading/agentes-e-eventos.md).

- **`GET /api/simulacao/agentes`**: agentes com perfil, estratégia, situação, intervalo, saldo, ordens abertas, operações e última atividade.
- **`POST /api/simulacao/agentes/{id}/iniciar`** e **`/parar`**: ligam ou desligam a execução automática. A situação fica gravada e é retomada depois de um reinício.
- **`GET /api/simulacao/atividades?agente=&limite=`**: últimas decisões dos agentes: ação, ativo, quantidade, preço, resultado (`EXECUTADA`, `PARCIAL`, `PENDENTE`, `CANCELADA` ou `RECUSADA`) e motivo.
- **`POST /api/simulacao/eventos`**: dispara um evento de queda de preço.

  ```json
  { "ativo": 1, "variacaoPercentual": 10, "descricao": "Resultado trimestral abaixo do esperado" }
  ```

  - `variacaoPercentual` vai de 1 a 50, com até duas casas decimais.
  - `descricao` é opcional, com até 150 caracteres.
  - Resposta 201: o evento, com o preço de referência anterior e o novo.
- **`GET /api/simulacao/eventos`**: eventos disparados.
- **`GET /api/simulacao/referencias`**: para cada ativo, o preço atual, o preço de referência usado pelos agentes e a diferença percentual entre eles.

### 4.8. Monitoramento e saúde

**`GET /api/monitoramento`**: resumo usado pelo Monitor do Sistema.

| Bloco | Conteúdo |
| --- | --- |
| `ordens` | Ordens recebidas, aceitas, duplicadas, recusadas, com erro, canceladas e com cancelamento recusado |
| `envioDeOrdens` e `cancelamentos` | Latência: amostras, média, p50, p95, p99 e máximo, em ms |
| `negociacoes` | Negociações executadas e volume financeiro |
| `tempoReal` | Conexões abertas, investidores conectados e mensagens enviadas |
| `recursos` | Memória, threads, processadores, uso de CPU e pool de conexões do banco |
| `seguranca` | Acessos negados, campos não permitidos, CSRF inválidos, logins recusados e logins bloqueados |

**`GET /actuator/health`**: `{"status":"UP"}` (200) ou `{"status":"DOWN"}` (503). Inclui o banco. Também há `/actuator/metrics`, que exige login e não é publicado pelo Nginx.

## 5. WebSocket `/ws/mercado`

- **Conexão.**
  - Exige sessão autenticada: o handshake leva o cookie `SESSION`. Sem sessão, a resposta é 401.
  - Pelo Nginx, use `ws://localhost:8081/ws/mercado`; direto no backend, `ws://localhost:8080/ws/mercado`.
- **Heartbeat.**
  - O servidor envia um ping a cada 10 s.
  - Se a conexão passar 30 s sem responder, ela é encerrada com o código 4000.
  - Cada abertura e cada encerramento são gravados em `conexao_cliente`, com o motivo.
- **Entrega após a transação.** As mensagens só saem depois que a transação foi confirmada no banco (`@TransactionalEventListener`). O cliente nunca vê algo que depois seria desfeito.

| `tipo` | Para quem | Campos |
| --- | --- | --- |
| `MERCADO_ATUALIZADO` | Todos | `sequencia`, `ativoId`, `codigoAtivo`, `precoAtual`, `emitidoEm`. A sequência é crescente, para o cliente descartar mensagens antigas |
| `ORDEM_ATUALIZADA` | Só o dono da ordem | `ordemId`, `ativoId`, `codigoAtivo`, `lado`, `status`, `quantidade`, `quantidadeRestante`, `quantidadeExecutadaAgora`, `precoExecucao`, `emitidoEm` |
| `EVENTO_ECONOMICO` | Todos | `eventoId`, `ativoId`, `codigoAtivo`, `variacaoPercentual`, `descricao`, `precoReferenciaAnterior`, `precoReferencia`, `emitidoEm` |
| `INVESTIDORES_CONECTADOS` | Todos | `quantidade` |
| `ORDEM_RECUSADA` | Só o investidor que enviou, em todas as abas | `ativoId`, `lado`, `quantidade`, `preco`, `status` (400, 404 ou 409), `motivo`, `rastreio`, `emitidoEm`. Enviada no momento da recusa, além da resposta HTTP |
| `SALA_MERCADO` | Todos | `evento` (`ENTRADA` ou `SAIDA`), `investidorId`, `nome`, `motivo` (na saída: `ENCERRADA_PELO_CLIENTE`, `QUEDA_DE_REDE`, `SEM_RESPOSTA` etc.), `presentes`, `emitidoEm` |

**Sala do mercado.** Um investidor entra na sala quando abre o primeiro WebSocket e sai quando fecha o último; outras abas do mesmo investidor não geram novos avisos. O botão **Sair da sala** do Home Broker fecha o WebSocket com o código 1000 e para a reconexão automática; **Entrar na sala** reabre e faz a recuperação de estado.

O WebSocket serve para avisar o cliente, não é a fonte oficial dos dados. Depois de uma reconexão, o cliente consulta `GET /api/conexoes/recuperacao` (seção 4.6).

## 6. Exemplo com curl

Requer a API no ar, `curl` e `jq`. Troque `API_URL` por `http://localhost:8081` para passar pelo Nginx.

```bash
API_URL=http://localhost:8080
COOKIES=$(mktemp)
EMAIL="investidor-$(date +%s)@example.com"
read -rsp "Senha para a conta de teste: " SENHA; echo

csrf() {
  curl -sS -b "$COOKIES" -c "$COOKIES" "$API_URL/api/auth/csrf" | jq -r '.dados.token'
}

curl -sS -b "$COOKIES" -c "$COOKIES" -H 'Content-Type: application/json' -H "X-CSRF-TOKEN: $(csrf)" \
  -d "{\"nome\":\"Investidor Exemplo\",\"email\":\"$EMAIL\",\"senha\":\"$SENHA\"}" "$API_URL/api/auth/cadastro" | jq

curl -sS -b "$COOKIES" -c "$COOKIES" -H 'Content-Type: application/json' -H "X-CSRF-TOKEN: $(csrf)" \
  -d "{\"email\":\"$EMAIL\",\"senha\":\"$SENHA\"}" "$API_URL/api/auth/login" | jq

curl -sS -b "$COOKIES" "$API_URL/api/ativos" | jq '.dados'
curl -sS -b "$COOKIES" "$API_URL/mercado/investidores/me/saldo" | jq '.dados'

curl -sS -b "$COOKIES" -c "$COOKIES" -H 'Content-Type: application/json' -H "X-CSRF-TOKEN: $(csrf)" \
  -H "Idempotency-Key: exemplo-$(date +%s)" \
  -d '{"ativo":1,"tipo":"COMPRA","quantidade":1,"preco":1.00}' "$API_URL/ordens" | jq

curl -sS -b "$COOKIES" "$API_URL/ordens" | jq '.dados[0]'
curl -sS -b "$COOKIES" "$API_URL/api/ativos/1/livro-ofertas" | jq '.dados'
rm "$COOKIES"
```

Uma conta nova começa com saldo zero. Por isso, a compra do exemplo recebe 409 até o investidor ter saldo.

A [coleção Bruno](../../backend/bruno/README.md) tem as mesmas chamadas prontas, organizadas por funcionalidade.

## 7. Referências

- [Issue #13: especificação da API REST](https://github.com/nataliassantoz/Distributed-Stock-Exchange-Simulator/issues/13)
- [Regras de mercado](../01-business/market-rules.md)
- [Livro de ofertas](../04-trading/order-book.md) e [Matching Engine](../04-trading/matching-engine.md)
- [Agentes e eventos econômicos](../04-trading/agentes-e-eventos.md)
- [Modelo de dados](../03-database/der.md)
- [Modelo de consistência](../02-architecture/consistency-model.md) e [tolerância a falhas](../02-architecture/fault-tolerance.md)
- [Evidências de segurança](../05-tests/seguranca-e-conteineres.md) e [observabilidade](../05-tests/observabilidade.md)
