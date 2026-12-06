# Modelo de consistência

## 1. Objetivo

Registrar como o sistema mantém os dados coerentes durante compras e vendas, inclusive com muitos clientes e agentes ao mesmo tempo ([issue #7](https://github.com/nataliassantoz/Distributed-Stock-Exchange-Simulator/issues/7)). A seção 3 descreve os mecanismos que de fato foram implementados.

## 2. Tipos de consistência por componente

- **Forte:** quem lê ou altera vê um estado confirmado e único; nenhum recurso é usado duas vezes.
- **Eventual:** a informação exibida pode atrasar um pouco, mas converge para o estado oficial do banco.

| Componente | Consistência | Como é garantida |
| --- | --- | --- |
| Saldo do investidor | **Forte** | Lock da linha do usuário, reserva na mesma transação da ordem e `CHECK (saldo_reservado <= saldo_caixa)` |
| Carteira | **Forte** | Lock da posição, reserva de ações e `CHECK (quantidade_reservada <= quantidade)` |
| Livro de ofertas e matching | **Forte**, serializado por ativo | Lock do ativo durante admissão, casamento e cancelamento |
| Negociações | **Forte** no registro | Gravadas na mesma transação que muda ordens, saldos, carteiras e preço |
| Preço atual do ativo | **Forte** no banco | Atualizado na transação da negociação |
| Telas do Home Broker | **Eventual** | WebSocket após o commit; reconsulta REST depois de reconexão |
| Preço de referência dos agentes | **Eventual**, em memória | Só orienta decisões; não é dado oficial |

## 3. Mecanismos implementados

### 3.1. Transações e locks

Admissão, cancelamento e execução de uma ordem acontecem numa única transação (`@Transactional`), nesta ordem:

1. **Lock do ativo** (`SELECT … FOR UPDATE`, `AtivoRepository.buscarParaAtualizacao`).
   - Serializa tudo o que mexe no livro daquele ativo.
   - A próxima `sequencia_chegada` sai do próprio ativo (`ultima_sequencia_ordem`). A ordem de chegada é, portanto, a ordem em que o servidor obteve o lock, e não o relógio do cliente.
   - Ativos diferentes são processados em paralelo.
2. **Lock dos investidores envolvidos**, sempre em ordem crescente de id.
   - Com a mesma ordem de bloqueio em todas as transações, não há deadlock entre duas ordens que envolvam os mesmos investidores em ativos diferentes.
3. **Reserva.**
   - Compra: `preço × quantidade` passa de disponível para reservado.
   - Venda: as ações passam para `quantidade_reservada`.
   - Se faltar recurso, a resposta é 409 e nada é gravado.
4. **Matching e liquidação.** Para cada negociação, na mesma transação:
   - atualiza as quantidades restantes das ordens;
   - transfere o dinheiro e devolve ao comprador a diferença entre o limite e o preço executado;
   - transfere as ações;
   - atualiza o preço do ativo;
   - grava a negociação.
5. **Commit.** Se qualquer passo falhar, tudo é desfeito: não existe negociação "pela metade".

O banco é a última barreira. As constraints `CHECK` em saldo, reservas, posições e quantidades restantes recusam qualquer estado inválido, mesmo que uma regra da aplicação falhe.

### 3.2. Idempotência

Uma ordem enviada com `Idempotency-Key` é única por `(usuario_id, chave_idempotencia)`, garantido por índice único.

- Se a resposta se perder e o cliente reenviar, recebe a ordem já existente.
- Mesmo com 5 reenvios em paralelo, só uma ordem é criada (`RecuperacaoFalhasTest`).

### 3.3. Eventos depois do commit

As mensagens WebSocket são publicadas com `@TransactionalEventListener`, ou seja, só depois do commit. O cliente nunca recebe um preço ou execução que depois seria desfeito.

- `MERCADO_ATUALIZADO` tem sequência crescente, para o cliente descartar mensagens fora de ordem.
- O WebSocket só avisa. Quando há dúvida, por exemplo após uma reconexão, o cliente reconsulta a API, que lê do banco.

### 3.4. Leitura consistente na recuperação

`GET /api/conexoes/recuperacao` lê saldo, carteira, ordens e negociações numa transação `REPEATABLE_READ`. Assim, o retrato devolvido é de um único instante, mesmo com negociações acontecendo enquanto a leitura roda.

## 4. Exemplo

Um investidor tem R$ 1.000 disponíveis e envia, ao mesmo tempo, duas compras de R$ 800.

1. As duas requisições disputam o lock do ativo e do investidor. A primeira reserva R$ 800 e confirma.
2. A segunda só lê o saldo depois do commit da primeira. Vê R$ 200 disponíveis e recebe 409 "Saldo disponível insuficiente para a compra".
3. O `ConcorrenciaTest` verifica esse e outros cenários: o total de dinheiro e de ações do sistema permanece igual antes e depois.

## 5. Escolhas e limites

- **Lock pessimista em vez de otimista.** No livro de um mesmo ativo há muita disputa. Com versionamento otimista, as ordens falhariam e precisariam ser repetidas, o que mudaria a ordem de chegada. O lock pessimista mantém a fila justa, ao custo de serializar o ativo. Nos testes de carga, o envio de ordens é a operação que mais cresce com 20 participantes.
- **Sem transação distribuída.** Como o estado crítico está num único banco, não há necessidade de 2PC, sagas ou consenso.
- **Várias instâncias do backend.** Os locks e as sessões já estão no banco e funcionariam com várias instâncias. Os eventos de tempo real e a referência dos agentes, não (veja a [arquitetura](architecture-diagram.md#6-monólito-modular-ou-microsserviços)).
- **Consistência eventual da tela não permite perder negociação confirmada.** O que foi confirmado no banco é sempre recuperável pela API.

## 6. Referências

- [Arquitetura](architecture-diagram.md)
- [Tolerância a falhas](fault-tolerance.md)
- [Livro de ofertas](../04-trading/order-book.md) e [Matching Engine](../04-trading/matching-engine.md)
- [Testes de concorrência e carga](../05-tests/concorrencia-e-carga.md)
