# TEST-003 — Validação do Livro de Ofertas

Validação do requisito R6 solicitada na [issue #32](https://github.com/nataliassantoz/Distributed-Stock-Exchange-Simulator/issues/32). A seção 4 do enunciado descreve prioridade por preço e desempate por chegada. A seção 6 descreve três investidores conectados, com duas compras e uma venda. Os trechos consultados estão nas [regras para compras](https://github.com/user-attachments/assets/35c90473-a60b-40ac-989d-8e37c2a2f113), nas [regras para vendas](https://github.com/user-attachments/assets/0cf14a49-11d1-4ce5-ae67-b965e572a25f) e no [exemplo multiplayer](https://github.com/user-attachments/assets/1356db36-7ed8-4ac3-ba36-08aaf828000d).

## Roteiro manual

1. Inicie a API e o PostgreSQL de desenvolvimento. Abra a coleção Bruno e siga o [roteiro de ordens](../../backend/bruno/ordens/README.md) para configurar a sessão, o CSRF e o ID do ativo.
2. Cadastre e autentique João, Maria e Pedro em sessões independentes, mantendo os três conectados. Cadastre dois ativos de teste com preço inicial e atual de R$ 99,00. Prepare R$ 1.000,00 de caixa para cada comprador e cinco unidades de cada ativo na posição de Pedro. Consulte o primeiro livro e confirme que ambas as filas estão vazias e que os melhores preços são `null`.
3. Envie as ordens da tabela na ordem indicada, com uma unidade em cada envio. Aguarde a resposta `201` e anote o ID de cada ordem. No exemplo multiplayer, o preço de R$ 101,00 foi escolhido para testar simultaneamente o empate entre compradores e a permanência das ordens quando compra e venda são compatíveis. Os preços do segundo cenário vêm da [issue #31 — BOOK-004](https://github.com/nataliassantoz/Distributed-Stock-Exchange-Simulator/issues/31).

| Ativo | Envio | Investidor | Lado | Preço |
| --- | --- | --- | --- | ---: |
| TEST32MULTI | A | João | Compra | R$ 101,00 |
| TEST32MULTI | B | Maria | Compra | R$ 101,00 |
| TEST32MULTI | C | Pedro | Venda | R$ 101,00 |
| TEST32NUM | D | João | Compra | R$ 100,00 |
| TEST32NUM | E | Maria | Compra | R$ 101,00 |
| TEST32NUM | F | Pedro | Venda | R$ 103,00 |
| TEST32NUM | G | Pedro | Venda | R$ 102,00 |

4. Consulte cada ativo em `GET /api/ativos/{ativoId}/livro-ofertas`. Identifique as ofertas pelos IDs anotados.

| Ativo | Compras esperadas | Vendas esperadas | `bestBid` | `bestAsk` |
| --- | --- | --- | ---: | ---: |
| TEST32MULTI | A, B | C | 101,00 | 101,00 |
| TEST32NUM | E, D | G, F | 101,00 | 102,00 |

5. Confirme que as sete ordens continuam pendentes com a quantidade integral e a reserva ativa. Confira que os saldos em caixa, as quantidades totais na carteira e os preços atuais dos ativos continuam iguais aos valores iniciais.

```sql
SELECT o.id, a.ticker, o.tipo, o.sequencia_chegada, o.quantidade_original,
       o.quantidade_restante, o.status, o.reserva_ativa
FROM ordem o
JOIN ativo a ON a.id = o.ativo_id
WHERE a.ticker IN ('TEST32MULTI', 'TEST32NUM')
ORDER BY o.id;
```

## Evidências da execução

Roteiro executado em 30/11/2026 contra a API local do commit `db75835` com PostgreSQL 15.13 em um banco isolado. As chamadas HTTP foram executadas por um cliente de teste com três sessões independentes. Os três cadastros e os sete registros de ordens retornaram HTTP `201`. Os três logins e as três consultas de livro retornaram `200`.

Trechos de `dados` retornados pela API, formatados para leitura.

```json
{"ativo":1,"compras":[],"vendas":[],"bestBid":null,"bestAsk":null}
```

```json
{
  "ativo": 1,
  "compras": [
    {"id": 1, "preco": 101.00, "quantidadeRestante": 1},
    {"id": 2, "preco": 101.00, "quantidadeRestante": 1}
  ],
  "vendas": [{"id": 3, "preco": 101.00, "quantidadeRestante": 1}],
  "bestBid": 101.00,
  "bestAsk": 101.00
}
```

```json
{
  "ativo": 2,
  "compras": [
    {"id": 5, "preco": 101.00, "quantidadeRestante": 1},
    {"id": 4, "preco": 100.00, "quantidadeRestante": 1}
  ],
  "vendas": [
    {"id": 7, "preco": 102.00, "quantidadeRestante": 1},
    {"id": 6, "preco": 103.00, "quantidadeRestante": 1}
  ],
  "bestBid": 101.00,
  "bestAsk": 102.00
}
```

Resultado da consulta SQL, com `t` indicando reserva ativa.

```text
id|ticker|tipo|sequencia|original|restante|status|reserva_ativa
1|TEST32MULTI|COMPRA|1|1|1|PENDENTE|t
2|TEST32MULTI|COMPRA|2|1|1|PENDENTE|t
3|TEST32MULTI|VENDA|3|1|1|PENDENTE|t
4|TEST32NUM|COMPRA|1|1|1|PENDENTE|t
5|TEST32NUM|COMPRA|2|1|1|PENDENTE|t
6|TEST32NUM|VENDA|3|1|1|PENDENTE|t
7|TEST32NUM|VENDA|4|1|1|PENDENTE|t
```

O PostgreSQL registrou R$ 1.000,00 de caixa para cada comprador, com reservas de R$ 201,00 para João e R$ 202,00 para Maria. Pedro manteve cinco unidades em cada ativo, com uma unidade reservada em TEST32MULTI e duas em TEST32NUM. O preço atual dos dois ativos permaneceu em R$ 99,00.

## Resultado

**Aprovado para R6.** O livro separou compras e vendas por ativo. A compra de João precedeu a de Maria no empate, e o cenário BOOK-004 retornou R$ 101,00 na compra e R$ 102,00 na venda. Mesmo com os dois lados a R$ 101,00 no exemplo multiplayer, as ordens continuaram abertas e os recursos permaneceram reservados, sem sinais de execução prematura.
