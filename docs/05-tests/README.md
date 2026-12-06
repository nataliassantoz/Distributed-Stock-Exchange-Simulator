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
| R4 Consulta de ativos | `AtivosTest`, `AtivosBuscaTest` | Campos expostos, lista vazia, busca por nome e código, curingas tratados como texto |
| R5 Envio de ordens | `OrdemTest`, `OrdensTest` | Investidor vem da sessão; validações; reservas; cancelamento sem liberar duas vezes |
| R6 Livro de ofertas | `OrderBookTest`, `OrdensTest` | Prioridade preço-tempo, melhores preços, lado vazio e quantidades restantes |
| R7 Matching Engine | `MatchingEngineTest`, `LiquidacaoNegociacaoTest` | Execução pelo preço do livro, oferta própria ignorada, execução parcial, liquidação de saldo e carteira, diferença da reserva devolvida |
| R8 Tempo real | `MercadoWebSocketTest`, `SincronizacaoClientesTest` | WebSocket exige login; dois ou três clientes recebem preço e livro; a atualização de uma ordem só chega ao dono |
| R9 Persistência | `PersistenciaReinicioTest` | Ordens, negociações, saldo, carteira e sessão sobrevivem a um reinício do contexto |
| R10 Agentes e eventos | `EstrategiasAgentesTest`, `AgentesTest`, `AgendamentoAgentesTest` | Estratégias distintas, reação ao evento econômico e execução autônoma |
| R11 Recuperação de falhas | `RecuperacaoFalhasTest` | Fechamento normal, queda de rede e cliente sem resposta detectados; recuperação do estado alterado durante a queda; reenvio sem duplicar; conexões encerradas no reinício |
| R12 Concorrência e carga | `ConcorrenciaTest`, `CargaTest` | Ordens conflitantes não criam saldo nem ações; cancelamento e execução simultâneos; 5 e 20 participantes sem inconsistência |
| R13 Observabilidade | `ObservabilidadeTest` | Ciclo de vida da ordem nos logs estruturados e no rastreamento; recusas e reenvios registrados; métricas do monitor |
| R14 Segurança | `SegurancaTest` | Acesso só ao que é seu; sem sessão ou CSRF não passa; bloqueio por força bruta; id da sessão fora do JavaScript |
| R15 Contêineres | `DistributedStockExchangeSimulatorApplicationIT` e teste de inicialização manual | Banco, Flyway e health check; os 3 contêineres sobem `healthy` e mantêm os dados |

### Resultado da execução

`./mvnw test` na branch `docs/doc-003-documentacao-api`, depois do merge com a `develop`, em 06/12/2026: **71 testes em 23 classes, 0 falhas, 0 erros e 0 ignorados**.

## 3. Concorrência e carga

Detalhes em [concorrencia-e-carga.md](concorrencia-e-carga.md).

**Concorrência.** Três cenários conflitantes, rodados ao mesmo tempo, mantêm o caixa e as ações do sistema constantes:

- vários investidores disputando o mesmo saldo e as mesmas ações;
- o mesmo investidor enviando ordens que juntas passam do saldo;
- cancelamento e execução da mesma ordem ao mesmo tempo.

**Carga (PostgreSQL).** Cada participante tem um WebSocket aberto e executa 15 ciclos de enviar, cancelar, consultar o livro e consultar o saldo. Os dois agentes rodam ao mesmo tempo.

| Participantes | Requisições | Erros | Vazão | p50 | p95 | p99 |
| --- | --- | --- | --- | --- | --- | --- |
| 5 | 240 | 0 | 130 req/s | 15 ms | 124 ms | 152 ms |
| 20 | 963 | 0 | 181 req/s | 76 ms | 245 ms | 392 ms |

- **Gargalo.** Envio e cancelamento são as operações que mais crescem com a carga, porque todos disputam o lock do mesmo ativo. É o custo de serializar o livro para garantir preço-tempo.
- **Uso de recursos.** Memória, CPU e conexões do banco aparecem durante a execução no **Monitor do Sistema** (`/api/monitoramento`).
- **Não medido.** Cenários com 50 e 100 ou mais usuários, citados no enunciado, não foram medidos. O `CargaTest` roda 5 e 20 participantes, valores fixos no próprio teste.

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

- **Carga.** Medida com até 20 participantes simultâneos, em um servidor e um ativo. A meta de 50 e 100 ou mais usuários do enunciado não foi medida.
- **Instância única.** O WebSocket e o preço de referência dos agentes ficam na memória da instância. Para várias instâncias, seria preciso distribuir os eventos, por exemplo com Redis pub/sub. Sessões e dados já ficam no PostgreSQL.
- **Home Broker.** Não há testes automatizados do front. Ele foi validado de ponta a ponta nos roteiros manuais acima.
