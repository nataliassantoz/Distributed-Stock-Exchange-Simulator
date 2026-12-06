# Relatório de testes

Consolida a validação do sistema ([issue #57](https://github.com/nataliassantoz/Distributed-Stock-Exchange-Simulator/issues/57)): o que foi testado, como e com qual resultado. As evidências detalhadas ficam nos documentos desta pasta.

## 1. Estratégia

| Tipo | Como | Onde |
| --- | --- | --- |
| Automatizados | JUnit 5 com Spring Boot Test. Servidor HTTP real em porta aleatória, migrations Flyway reais e H2 em modo PostgreSQL. Usuários com sessão e CSRF, e clientes WebSocket reais | `backend/src/test` |
| Integração com PostgreSQL | Perfil Maven `integration` (Failsafe) | `DistributedStockExchangeSimulatorApplicationIT` |
| Carga | `CargaTest`, configurável, também executado contra o PostgreSQL do Docker | [concorrencia-e-carga.md](concorrencia-e-carga.md) |
| Manuais e demonstrações | Roteiros com dois ou mais navegadores, Bruno, DevTools e Docker | Documentos da seção 4 |

Para rodar, veja o [guia de execução](../00-getting-started/setup-and-run.md#9-testes).

## 2. Testes automatizados por requisito

| Requisito | Classes | O que garantem |
| --- | --- | --- |
| R1 Múltiplos clientes | `SessionTest`, `SessionServiceImplTest`, `InvestidoresTest`, `SincronizacaoClientesTest` | Dois usuários autenticados ao mesmo tempo; logout encerra só a própria sessão; três clientes veem o mesmo estado; duas abas contam como um investidor conectado |
| R2 Autenticação | `AutenticacaoTest`, `SessionTest` | Cadastro, login e `/me` identificam o mesmo usuário; duplicidade, dados inválidos e credenciais erradas são recusados; o id da sessão é trocado no login |
| R3 Home Broker | `IndicadoresHomeBrokerTest` | Preço médio ponderado, custo, valor atual e lucro/prejuízo da posição; preço médio apagado quando a posição zera e recalculado na recompra; recuperação de estado com o preço médio |
| R4 Consulta de ativos | `AtivosTest`, `AtivosBuscaTest`, `IndicadoresHomeBrokerTest` | Campos expostos, lista vazia, busca por nome e código, curingas tratados como texto; variação desde a abertura e volume negociado por ativo |
| R5 Envio de ordens | `OrdemTest`, `OrdensTest` | Investidor vem da sessão; validações; reservas; cancelamento sem liberar duas vezes |
| R6 Livro de ofertas | `OrderBookTest`, `OrdensTest` | Prioridade preço-tempo, melhores preços, lado vazio e quantidades restantes |
| R7 Matching Engine | `MatchingEngineTest`, `LiquidacaoNegociacaoTest` | Execução pelo preço do livro, oferta própria ignorada, execução parcial, liquidação de saldo e carteira, diferença da reserva devolvida |
| R8 Tempo real | `MercadoWebSocketTest`, `SincronizacaoClientesTest`, `SalaMercadoTest` | WebSocket exige login; dois ou três clientes recebem preço e livro; a atualização de uma ordem só chega ao dono; entrada e saída da sala avisadas aos demais, sem aviso duplicado por segunda aba; ordem recusada chega em tempo real só às abas de quem enviou |
| R9 Persistência | `PersistenciaReinicioTest` | Ordens, negociações, saldo, carteira e sessão sobrevivem a um reinício do contexto |
| R10 Agentes e eventos | `EstrategiasAgentesTest`, `AgentesTest`, `AgendamentoAgentesTest` | Estratégias distintas, reação ao evento econômico e execução autônoma |
| R11 Recuperação de falhas | `RecuperacaoFalhasTest` | Fechamento normal, queda de rede e cliente sem resposta detectados; recuperação do estado alterado durante a queda; reenvio sem duplicar; conexões encerradas no reinício |
| R12 Concorrência e carga | `ConcorrenciaTest`, `CargaTest` | Ordens conflitantes não criam saldo nem ações; cancelamento e execução simultâneos; de 5 a 200 participantes sem inconsistência |
| R13 Observabilidade | `ObservabilidadeTest` | Ciclo de vida da ordem nos logs estruturados e no rastreamento; recusas e reenvios registrados; métricas do monitor |
| R14 Segurança | `SegurancaTest` | Acesso só ao que é seu; sem sessão ou CSRF não passa; bloqueio por força bruta; id da sessão fora do JavaScript |
| R15 Contêineres | `DistributedStockExchangeSimulatorApplicationIT` e teste de inicialização manual | Banco, Flyway e health check; os 3 contêineres sobem `healthy` e mantêm os dados |

### Resultado da execução

`./mvnw test` na branch `feat/pendencias-enunciado` em 06/12/2026: **76 testes em 25 classes, 0 falhas, 0 erros e 0 ignorados**.

## 3. Concorrência e carga

Detalhes em [concorrencia-e-carga.md](concorrencia-e-carga.md).

**Concorrência.** Três cenários conflitantes, rodados ao mesmo tempo, mantêm o caixa e as ações do sistema constantes:

- vários investidores disputando o mesmo saldo e as mesmas ações;
- o mesmo investidor enviando ordens que juntas passam do saldo;
- cancelamento e execução da mesma ordem ao mesmo tempo.

**Carga (PostgreSQL).** Cada participante tem um WebSocket aberto e executa 15 ciclos de enviar, cancelar, consultar o livro e consultar o saldo. Os dois agentes rodam ao mesmo tempo, e todos negociam o mesmo ativo.

| Participantes | Requisições | Erros | Vazão | Ordens/s | p50 | p95 | Execução de negócio p95 | CPU média | Heap máx. |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| 5 | 238 | 0 | 38 req/s | 12 | 64 ms | 379 ms | 538 ms | 18% | 102 MB |
| 20 | 966 | 0 | 57 req/s | 18 | 268 ms | 803 ms | 1,0 s | 19% | 138 MB |
| 50 | 2.410 | 0 | 56 req/s | 17 | 829 ms | 1,7 s | 2,2 s | 12% | 144 MB |
| 100 | 4.819 | 0 | 103 req/s | 32 | 860 ms | 1,9 s | 3,2 s | 12% | 177 MB |
| 200 | 9.625 | 0 | 117 req/s | 36 | 1,7 s | 3,0 s | 3,8 s | 12% | 303 MB |

- **Consistência.** Nenhum erro e nenhuma inconsistência de saldo ou carteira em nenhum nível.
- **Sobrecarga.** A partir de 100 participantes o p95 chega a 2 s, e com 200 a vazão para de crescer. As requisições esperam na fila em vez de falhar.
- **Gargalo.** Com a CPU baixa, o tempo vai para a espera: todas as ordens disputam o lock do mesmo ativo e ocupam o pool de 10 conexões, o que atrasa também as leituras.

## 4. Validações manuais e demonstrações

| Documento | Requisito | Resultado |
| --- | --- | --- |
| [multi-client-test.md](multi-client-test.md) | R1, R5 | Dois navegadores autenticados enviam ordens ao mesmo tempo, cada uma ligada ao próprio investidor ([evidências](evidencias/test-001)) |
| [order-book-validation.md](order-book-validation.md) | R6 | Livro com três investidores, desempate por chegada e cenários da issue #31 |
| [demonstracao-falha.md](demonstracao-falha.md) | R11 | Cliente offline e servidor reiniciado: reconexão automática e estado recuperado do banco, executados em 05/12/2026 |
| [observabilidade.md](observabilidade.md) | R13 | Ciclo de vida de ordens reconstruído pelos logs no Docker e pelo painel de rastreamento |
| [seguranca-e-conteineres.md](seguranca-e-conteineres.md) | R14, R15 | Tentativas indevidas recusadas e auditadas; os 3 contêineres `healthy` em 29 s, com dados preservados, sem root e com memória limitada |
| [back-001-validation.md](back-001-validation.md) | R15 | Fundação do backend: build, Flyway e health check no Docker |

## 5. Limitações conhecidas

- **Carga.** Medida com até 200 participantes simultâneos, em um servidor e um ativo. Não é um estudo de capacidade máxima.
- **Instância única.** O WebSocket e o preço de referência dos agentes ficam na memória da instância. Para várias instâncias, seria preciso distribuir os eventos, por exemplo com Redis pub/sub. Sessões e dados já ficam no PostgreSQL.
- **Home Broker.** Não há testes automatizados do front. Ele foi validado de ponta a ponta nos roteiros manuais acima.
