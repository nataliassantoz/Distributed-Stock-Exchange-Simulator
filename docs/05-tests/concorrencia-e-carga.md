# TEST-006 e TEST-007 — Concorrência e carga

Resultados dos testes de concorrência ([issue #50](https://github.com/nataliassantoz/Distributed-Stock-Exchange-Simulator/issues/50))
e do teste de carga simplificado ([issue #51](https://github.com/nataliassantoz/Distributed-Stock-Exchange-Simulator/issues/51)),
cobrindo o requisito **R12**.

Os dois testes são automatizados e usam o fluxo real do sistema: HTTP, autenticação com sessão e CSRF, `OrdensService`, Matching Engine e WebSocket.

```bash
cd backend
./mvnw test -Dtest=ConcorrenciaTest
./mvnw test -Dtest=CargaTest
```

Cada execução grava as tabelas em `backend/target/relatorios/concorrencia.md` e `backend/target/relatorios/teste-carga.md`.

## Como a consistência é garantida

- **Lock por ativo:** cada ordem trava a linha do ativo no banco (`PESSIMISTIC_WRITE`).
  - Ordens do mesmo ativo entram uma de cada vez, respeitando a sequência de chegada.
  - Ativos diferentes são processados em paralelo.
- **Lock dos investidores em ordem fixa:** os investidores envolvidos são travados sempre em ordem crescente de id, o que evita deadlock entre negociações cruzadas.
- **Uma transação por ordem:** reserva, negociações, saldos e carteiras são gravados juntos. Se algo falhar, nada fica pela metade.
- **Restrições no banco:** `CHECK` impede saldo negativo, reserva maior que o caixa e reserva de ações maior que a posição.

## TEST-006 — Ordens conflitantes simultâneas

Todas as requisições de cada cenário partem ao mesmo tempo, liberadas juntas por um `CountDownLatch`. Após cada cenário o teste verifica:

- **dinheiro e ações:** o caixa total e a quantidade total de ações não mudaram;
- **reservas:** o saldo reservado de cada investidor é igual à soma das suas compras abertas, e as ações reservadas são iguais à soma das suas vendas abertas;
- **saldos:** nenhum saldo ou posição ficou negativo.

| Cenário | Requisições | Aceitas / executadas | Recusadas / canceladas | Caixa total (antes → depois) | Ações (antes → depois) | Consistência |
| --- | --- | --- | --- | --- | --- | --- |
| 10 vendedores (10 ações cada) e 10 compradores com saldo para apenas 1 de 2 compras de 8 x R$ 50 | 30 | 20 | 10 | 6000 → 6000 | 100 → 100 | OK |
| Mesmo investidor com 10 compras e 10 vendas simultâneas, além do saldo e das ações | 20 | 6 | 14 | 100 → 100 | 12 → 12 | OK |
| Cancelamento e execução da mesma ordem ao mesmo tempo (15 rodadas) | 30 | 11 a 12 executadas | 3 a 4 canceladas | 1000 → 1000 | 100 → 100 | OK |

Resultados esperados e observados:

- No primeiro cenário, exatamente 80 ações foram negociadas (10 compradores x 8). A segunda compra de cada comprador foi recusada com 409 por saldo insuficiente.
- No segundo cenário, só passaram as ordens que cabiam no saldo de R$ 100 (3 compras de R$ 30) e nas 12 ações (3 vendas de 4).
- No terceiro cenário, cada rodada terminou ou executada ou cancelada, nunca as duas coisas. A reserva nunca foi liberada nem consumida duas vezes.

**Nenhuma inconsistência de saldo ou carteira foi observada.**

## TEST-007 — Teste de carga simplificado

### Condições

- **Execução:** 05/12/2026, backend Spring Boot e PostgreSQL 17 no Docker, máquina com 16 núcleos e Java 21.
- **Participantes:** 5 e depois 20 investidores simultâneos.
  - Cada investidor tem R$ 50.000 e 500 ações de um ativo de teste, e mantém um WebSocket aberto recebendo o tempo real.
  - Cada um executa 15 ciclos de: enviar ordem (compra ou venda entre R$ 49,50 e R$ 50,50, cruzando com as demais), cancelar a ordem a cada 3 ciclos se ainda estiver pendente, consultar o livro e consultar o saldo.
- **Agentes:** os 2 agentes automatizados operam ao mesmo tempo (a cada 500 ms e 250 ms).
- **Mesmo ativo:** todos negociam o mesmo ativo, o pior caso para o lock por ativo.

### Resultados (PostgreSQL)

| Participantes | Requisições | Erros | Recusadas (409) | Duração (s) | Vazão (req/s) | Média (ms) | p50 (ms) | p95 (ms) | p99 (ms) | Máx. (ms) | Mensagens WS recebidas |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| 5 | 240 | 0 | 6 | 1,8 | 130 | 37,0 | 15,3 | 124,4 | 152,4 | 218,0 | 569 |
| 20 | 963 | 0 | 24 | 5,3 | 181 | 106,2 | 76,2 | 244,9 | 391,7 | 424,0 | 7516 |

| Operação | p50 com 5 (ms) | p95 com 5 (ms) | p50 com 20 (ms) | p95 com 20 (ms) |
| --- | --- | --- | --- | --- |
| Enviar ordem | 71,4 | 152,2 | 181,5 | 338,8 |
| Cancelar ordem | 60,7 | 127,1 | 145,3 | 246,7 |
| Consultar livro | 14,2 | 18,6 | 55,6 | 97,9 |
| Consultar saldo | 12,9 | 17,9 | 53,8 | 116,0 |

As recusadas (409) não são falhas: são vendas sem ações suficientes ou cancelamentos de ordens que já tinham sido executadas, como manda a regra de negócio.

### Comparação e comportamento observado

- **Nenhum erro e nenhuma inconsistência** nos dois cenários. Após cada um, o caixa total e as ações foram preservados e as reservas bateram com as ordens abertas.
- **Vazão:** cresceu de 130 para 181 req/s ao passar de 5 para 20 participantes.
- **Leituras:** livro e saldo ficaram abaixo de 120 ms no p95, mesmo com 20 participantes.
- **Envio e cancelamento de ordens:** foram as operações que mais cresceram (p50 de 71 → 181 ms), porque todos disputam o lock do mesmo ativo. É o custo esperado de serializar o livro para garantir preço-tempo e consistência.
- **Tempo real:** com 20 participantes, os clientes receberam 7.516 mensagens WebSocket sem desconexões.

### Como reproduzir com PostgreSQL

Por padrão o `CargaTest` usa H2 em memória. Para medir com o PostgreSQL do Docker sem tocar no banco de desenvolvimento:

1. Crie um banco separado:

   ```bash
   docker exec stock-exchange-postgres psql -U stock_user -d stock_exchange -c "create database stock_exchange_carga"
   ```

2. Carregue o `.env` do backend e rode o teste apontando para esse banco:

   ```bash
   cd backend
   set -a; . ./.env; set +a
   ./mvnw test -Dtest=CargaTest -Dcarga.db.url=jdbc:postgresql://localhost:5433/stock_exchange_carga \
     -Dcarga.db.usuario=stock_user -Dcarga.db.senha="$POSTGRES_PASSWORD"
   ```

3. Apague o banco no final:

   ```bash
   docker exec stock-exchange-postgres psql -U stock_user -d stock_exchange -c "drop database stock_exchange_carga"
   ```

## Limitações

- O teste mede um único servidor e um único ativo. Não é um estudo de capacidade máxima, conforme o escopo da issue.
- As conexões WebSocket ficam na memória de cada instância do backend. Para várias instâncias, os eventos precisariam ser distribuídos entre elas por um pub/sub, como Redis.
