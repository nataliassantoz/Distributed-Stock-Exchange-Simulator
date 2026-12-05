# OBS-001: Logs estruturados por ordem

Este documento é a evidência da [issue #49](https://github.com/nataliassantoz/Distributed-Stock-Exchange-Simulator/issues/49) e cobre o requisito **R13**. Cada ordem recebe um identificador próprio e todas as etapas do seu ciclo de vida são registradas em logs estruturados. Assim, o fluxo de uma ordem pode ser reconstruído pelos logs ou pela própria tela do Home Broker.

## Identificadores

| Identificador | Origem | Para que serve |
| --- | --- | --- |
| `rastreio` (ex.: `ORD-361FBD8187954229`) | Gerado quando a ordem chega ao servidor e gravado na coluna `ordem.rastreio` | Identifica a ordem do início ao fim, inclusive em requisições de outros investidores que a executam |
| `ordemId` | Id da ordem no banco | Aparece em todos os eventos a partir do registro |
| `correlacaoId` | Cabeçalho `X-Correlation-Id`; o servidor gera um quando o cliente não envia, e o devolve na resposta | Liga os eventos à requisição HTTP que os causou. Nas rodadas dos agentes o valor é `AGENTE-<id>-...` |

As ordens criadas antes da migração `V10` recebem o código `ORD-LEGADO-<id>`.

## Ciclo de vida registrado

| Evento | Quando acontece |
| --- | --- |
| `ORDER_RECEIVED` | A requisição chegou, antes de qualquer validação de saldo |
| `ORDER_DUPLICATE` | A mesma `Idempotency-Key` foi reenviada; a ordem existente é devolvida |
| `ORDER_REJECTED` | Recusada (saldo ou ações insuficientes, ativo inexistente, cancelamento inválido), com `status` e `motivo` |
| `RESERVE_CREATED` | Saldo ou ações reservados |
| `ORDER_REGISTERED` | Gravada com a sequência de chegada |
| `MATCH_FOUND` | O Matching Engine encontrou contrapartes compatíveis |
| `TRADE_EXECUTED` | Negociação executada; registrada para as duas ordens, cada uma com o rastreio da outra |
| `ORDER_PARTIALLY_FILLED` / `ORDER_FILLED` | Execução parcial ou total |
| `ORDER_BOOKED` | O restante ficou aguardando no livro |
| `CANCEL_REQUESTED`, `RESERVE_RELEASED`, `ORDER_CANCELLED` | Cancelamento |
| `CLIENTS_NOTIFIED` | Após o commit, quando o WebSocket envia `ORDEM_ATUALIZADA`. Registra as conexões e as mensagens entregues; `entregue=false` indica investidor desconectado, que recupera o estado na reconexão |

## Formato dos logs

No Docker, o backend escreve os logs em JSON no padrão Logstash (`LOGGING_STRUCTURED_FORMAT_CONSOLE=logstash` no `docker-compose.yml`). Os eventos de ordem usam o logger `mercado.ordens`. Cada campo é uma chave do JSON e a mensagem também é legível:

```json
{"@timestamp":"2026-12-05T18:22:11.263888119Z","message":"TRADE_EXECUTED rastreio=ORD-361FBD8187954229 ordem=51 PETR4 negociacaoId=21 quantidade=1 precoExecucao=29.00 ordemContraparte=52 rastreioContraparte=ORD-2DE3F815C0AB4E43","logger_name":"mercado.ordens","thread_name":"http-nio-8080-exec-8","level":"INFO","correlacaoId":"4eb80e7e-1986-41ff-9ad7-75251cd10738","evento":"TRADE_EXECUTED","rastreio":"ORD-361FBD8187954229","ordemId":51,"investidorId":1,"ativo":"PETR4","negociacaoId":21,"quantidade":1,"precoExecucao":29.00,"ordemContraparte":52,"rastreioContraparte":"ORD-2DE3F815C0AB4E43"}
```

Para ver os logs em texto comum no Docker, suba com `LOG_FORMATO=` vazio. Fora do Docker o padrão é texto, e a mensagem continua trazendo o evento, o rastreio e a ordem.

## Como filtrar uma ordem

O código de rastreio aparece em Minhas Ordens → **Rastrear**.

```bash
docker logs backend-backend-1 2>&1 | grep '"rastreio":"ORD-361FBD8187954229"'
```

Com `jq`, apenas a sequência de eventos:

```bash
docker logs backend-backend-1 2>&1 | grep '^{' | jq -c 'select(.rastreio == "ORD-361FBD8187954229") | [."@timestamp", .evento, .ordemId, .quantidade]'
```

Ao filtrar só por `ORD-...` sem a chave `"rastreio":`, também aparecem os eventos da contraparte que citam a ordem no campo `rastreioContraparte`. Isso é útil para ver os dois lados de um negócio.

## Reconstrução do fluxo (execução no Docker em 05/12/2026)

O cenário foi uma compra de 2 PETR4 a R$ 29,00 (ordem 51). Em seguida, outro investidor vendeu 3 PETR4 a R$ 29,00 (ordem 52). A venda executou primeiro 2 ações com a ordem 49, que tinha preço melhor, e depois 1 ação com a ordem 51.

| Horário | Evento | Requisição (`correlacaoId`) | Detalhes |
| --- | --- | --- | --- |
| 18:22:06.763 | `ORDER_RECEIVED` | 840958cf… (comprador) | COMPRA, 2 x R$ 29,00, com chave de envio |
| 18:22:06.787 | `RESERVE_CREATED` | 840958cf… | R$ 58,00 reservados |
| 18:22:06.787 | `ORDER_REGISTERED` | 840958cf… | sequência de chegada 49 |
| 18:22:06.788 | `ORDER_BOOKED` | 840958cf… | 2 restantes no livro |
| 18:22:06.804 | `CLIENTS_NOTIFIED` | 840958cf… | 2 conexões, 2 mensagens entregues |
| 18:22:11.263 | `TRADE_EXECUTED` | 4eb80e7e… (vendedor) | negócio 21, 1 x R$ 29,00, contraparte ordem 52 |
| 18:22:11.264 | `ORDER_PARTIALLY_FILLED` | 4eb80e7e… | 1 executada, 1 restante |
| 18:22:11.271 | `CLIENTS_NOTIFIED` | 4eb80e7e… | comprador avisado em tempo real |

Os eventos de 18:22:11 vêm da requisição do vendedor (`correlacaoId` diferente), mas mantêm o rastreio da ordem 51. É isso que permite seguir a ordem entre requisições de investidores diferentes.

## Rastreamento pelo Home Broker

`GET /ordens/{id}/rastreamento` devolve a linha do tempo da ordem e só responde ao dono da ordem; para os demais investidores retorna 404. Os eventos ficam em um buffer em memória com limite configurável (`mercado.observabilidade.capacidade-rastro`, padrão de 20.000 eventos). O campo `origem` indica de onde veio a linha do tempo:

- `eventos`: a linha do tempo completa vem dos eventos registrados;
- `misto`: o início foi reconstruído do banco (ordem anterior a um reinício ou à V10) e o restante vem dos eventos;
- `banco`: os eventos não estão mais em memória. A linha do tempo é reconstruída a partir da ordem e das negociações gravadas.

Na tela Minhas Ordens, o botão **Rastrear** abre a linha do tempo com o código de rastreio, o horário de cada etapa e o intervalo entre elas.

## Métricas (escalabilidade)

| Métrica (Micrometer) | Descrição |
| --- | --- |
| `mercado.ordens.processamento` | Timer por `operacao` (registrar, cancelar) e `resultado` (aceita, duplicada, recusada, cancelada, erro), com p50, p95 e p99 |
| `mercado.negociacoes` / `mercado.negociacoes.volume` | Negociações executadas e volume financeiro |
| `mercado.notificacoes` | Mensagens de tempo real entregues, por `tipo` (ordem, mercado) |
| `mercado.websocket.conexoes` / `mercado.websocket.investidores` | Conexões abertas e investidores conectados |
| `http.server.requests` | Latência HTTP com p50, p95 e p99 |

As métricas ficam em `/actuator/metrics`, que exige login. Um resumo pronto está em `GET /api/monitoramento`, exibido na tela **Monitor do Sistema**, que se atualiza a cada 2 s. A tela mostra:

- ordens por segundo e latência p95;
- negociações;
- conexões;
- memória, CPU e pool de conexões do banco.

## Testes automatizados

`ObservabilidadeTest` sobe a aplicação com logs em JSON, captura a saída e verifica:

| Cenário | Resultado esperado |
| --- | --- |
| Compra que executa contra uma venda no livro, com o comprador conectado no WebSocket | Sequência exata `ORDER_RECEIVED → RESERVE_CREATED → ORDER_REGISTERED → MATCH_FOUND → TRADE_EXECUTED → ORDER_FILLED → CLIENTS_NOTIFIED`. Todas as linhas têm o mesmo `rastreio` e `correlacaoId`, e `X-Correlation-Id` é devolvido na resposta |
| Venda parcialmente executada e depois cancelada, com o vendedor desconectado | 12 eventos, de `ORDER_RECEIVED` a `ORDER_CANCELLED`, com `CLIENTS_NOTIFIED entregue=false` enquanto desconectado |
| Endpoint de rastreamento | Mesma sequência dos logs; outro investidor recebe 404 |
| Ordem recusada por saldo | `ORDER_REJECTED` em nível WARN, com status 409 e motivo |
| Reenvio com a mesma chave | `ORDER_DUPLICATE` no rastreio da ordem original |
| Eventos fora da memória | Linha do tempo reconstruída do banco (`banco` e `misto`) |
| Monitor e métricas | Contagens de ordens, percentis, negociações e conexões; 401 sem login |

```bash
cd backend
./mvnw test -Dtest=ObservabilidadeTest
```
