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

Por padrão o `CargaTest` roda 5 e 20 participantes, para a suíte continuar rápida. Os níveis são configuráveis:

| Propriedade | Padrão | O que faz |
| --- | --- | --- |
| `carga.participantes` | `5,20` | Níveis de participantes, executados em sequência |
| `carga.limite-nominal` | `50` | Até este nível o p95 precisa ficar abaixo do máximo; acima dele o nível é de sobrecarga e o p95 só é registrado |
| `carga.p95-maximo-ms` | `2000` | p95 máximo aceito nos níveis nominais |
| `carga.db.url`, `carga.db.usuario`, `carga.db.senha` | H2 em memória | Banco usado na medição |

Em qualquer nível, erros e inconsistências de saldo ou carteira fazem o teste falhar.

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

## TEST-007 — Teste de carga com 5, 20, 50, 100 e 200 participantes

### Condições

- **Execução:** 06/12/2026, backend Spring Boot e PostgreSQL 17 no Docker (banco separado `stock_exchange_carga`), máquina com 16 núcleos e Java 21.
- **Níveis:** 5, 20, 50, 100 e 200 investidores simultâneos, um nível depois do outro.
  - Cada investidor tem R$ 50.000 e 500 ações de um ativo de teste, e mantém um WebSocket aberto recebendo o tempo real.
  - Cada um executa 15 ciclos de: enviar ordem (compra ou venda entre R$ 49,50 e R$ 50,50, cruzando com as demais), cancelar a ordem a cada 3 ciclos se ainda estiver pendente, consultar o livro e consultar o saldo.
- **Agentes:** os 2 agentes automatizados operam ao mesmo tempo (a cada 500 ms e 250 ms).
- **Mesmo ativo:** todos negociam o mesmo ativo, o pior caso para o lock por ativo.
- **Configuração padrão do backend:** pool de 10 conexões com o banco (Hikari) e 200 threads HTTP (Tomcat).
- **Medidas:** tempo de resposta de cada requisição; ordens por segundo; negociações geradas; tempo de execução de negociações (tempo do envio das ordens que executaram, total ou parcialmente, na hora); CPU do processo e maior uso de heap, amostrados a cada 250 ms. O servidor e os clientes rodam no mesmo processo de teste, então a CPU e a memória incluem os dois.

### Resultados (PostgreSQL)

| Participantes | Requisições | Erros | Recusadas (409) | Duração (s) | Vazão (req/s) | Média (ms) | p50 (ms) | p95 (ms) | p99 (ms) | Máx. (ms) | Mensagens WS recebidas |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| 5 | 238 | 0 | 5 | 6,3 | 38 | 124,5 | 63,7 | 379,1 | 537,9 | 562,8 | 589 |
| 20 | 966 | 0 | 34 | 17,0 | 57 | 336,3 | 268,0 | 802,8 | 1.083,9 | 1.322,2 | 7.591 |
| 50 | 2.410 | 0 | 73 | 43,3 | 56 | 882,8 | 828,5 | 1.731,0 | 2.326,5 | 3.106,2 | 45.715 |
| 100 | 4.819 | 0 | 172 | 46,9 | 103 | 968,2 | 860,0 | 1.924,1 | 3.185,7 | 3.819,6 | 177.410 |
| 200 | 9.625 | 0 | 311 | 82,2 | 117 | 1.694,6 | 1.696,3 | 3.008,1 | 3.840,3 | 4.077,1 | 708.320 |

| Participantes | Ordens/s | Negociações | Negociações/s | Execução p50 (ms) | Execução p95 (ms) | CPU média (%) | CPU máx. (%) | Heap máx. (MB) |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| 5 | 12 | 47 | 8 | 226,4 | 537,9 | 18 | 26 | 102 |
| 20 | 18 | 187 | 11 | 602,5 | 1.011,1 | 19 | 23 | 138 |
| 50 | 17 | 488 | 11 | 1.200,3 | 2.236,0 | 12 | 24 | 144 |
| 100 | 32 | 964 | 21 | 1.129,3 | 3.178,5 | 12 | 26 | 177 |
| 200 | 36 | 1.903 | 23 | 2.161,9 | 3.829,0 | 12 | 24 | 303 |

| Operação | p50 / p95 com 5 (ms) | com 20 | com 50 | com 100 | com 200 |
| --- | --- | --- | --- | --- | --- |
| Enviar ordem | 212 / 455 | 575 / 1.011 | 1.147 / 2.235 | 1.122 / 3.176 | 2.137 / 3.825 |
| Cancelar ordem | 204 / 394 | 421 / 751 | 979 / 1.567 | 979 / 1.720 | 1.574 / 2.556 |
| Consultar livro | 54 / 130 | 174 / 432 | 706 / 1.271 | 752 / 1.308 | 1.421 / 2.394 |
| Consultar saldo | 51 / 83 | 161 / 448 | 691 / 1.245 | 757 / 1.289 | 1.485 / 2.317 |

As recusadas (409) não são falhas: são vendas sem ações suficientes ou cancelamentos de ordens que já tinham sido executadas, como manda a regra de negócio.

### Comparação e comportamento sob sobrecarga

- **Consistência em todos os níveis.** Nenhum erro e nenhuma inconsistência, nem com 200 participantes. Após cada nível, o caixa total e as ações foram preservados, as reservas bateram com as ordens abertas e nenhum saldo ficou negativo.
- **50 participantes (nível nominal).** p95 de 1,7 s, abaixo da meta de 2 s que o teste exige até 50 participantes.
- **100 participantes.** p95 de 1,9 s, no limite da meta, e vazão de 103 req/s. Foi tratado como início da sobrecarga: numa execução anterior o p95 passou de 2 s.
- **200 participantes (sobrecarga).** O sistema continuou correto e sem erros, mas o tempo de resposta cresceu (p50 de 1,7 s, p95 de 3 s). A vazão quase não subiu em relação a 100 (117 contra 103 req/s): as requisições passam a esperar na fila em vez de falhar.
- **Onde está o gargalo.** A CPU ficou entre 12% e 26%: o servidor passa a maior parte do tempo esperando, não processando.
  - Todas as ordens do mesmo ativo passam, uma de cada vez, pelo lock da linha do ativo, para garantir preço-tempo e consistência.
  - Enquanto esperam esse lock, as ordens ocupam conexões do pool de 10. Por isso até as leituras (livro e saldo), que não usam o lock, ficam mais lentas a partir de 50 participantes.
  - Como seriam reduzidos: um pool de conexões maior, separar as leituras das escritas, ou distribuir os ativos entre instâncias. Ativos diferentes já são processados em paralelo.
- **Negociações.** A geração de negócios cresceu com a carga (de 8 para 23 por segundo). O tempo para uma ordem executar na hora acompanhou a fila do lock (p50 de 0,2 s com 5 participantes e 2,2 s com 200).
- **Memória.** O heap máximo foi de 102 MB para 303 MB com 200 investidores. A maior parte é dos próprios clientes de teste e das 708 mil mensagens WebSocket recebidas.
- **Tempo real.** Todas as conexões continuaram abertas; com 200 participantes, os clientes receberam mais de 700 mil mensagens.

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
   ./mvnw test -Dtest=CargaTest -Dcarga.participantes=5,20,50,100,200 \
     -Dcarga.db.url=jdbc:postgresql://localhost:5433/stock_exchange_carga \
     -Dcarga.db.usuario=stock_user -Dcarga.db.senha="$POSTGRES_PASSWORD"
   ```

3. Apague o banco no final:

   ```bash
   docker exec stock-exchange-postgres psql -U stock_user -d stock_exchange -c "drop database stock_exchange_carga"
   ```

## Limitações

- O teste mede um único servidor e um único ativo. Não é um estudo de capacidade máxima, conforme o escopo da issue.
- Clientes e servidor rodam na mesma máquina e no mesmo processo; em produção a CPU e a memória do servidor seriam menores que as medidas aqui.
- As conexões WebSocket ficam na memória de cada instância do backend. Para várias instâncias, os eventos precisariam ser distribuídos entre elas por um pub/sub, como Redis.
