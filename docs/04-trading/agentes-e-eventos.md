# Agentes automatizados e eventos econômicos

Este documento explica como funcionam os agentes e os eventos econômicos e como um evento se propaga pelo mercado. Atende ao requisito **R10** e às issues [#43](https://github.com/nataliassantoz/Distributed-Stock-Exchange-Simulator/issues/43), [#44](https://github.com/nataliassantoz/Distributed-Stock-Exchange-Simulator/issues/44) e [#45](https://github.com/nataliassantoz/Distributed-Stock-Exchange-Simulator/issues/45).

## 1. Princípio

Um agente é um investidor como qualquer outro. Ele tem um usuário do tipo `AGENTE`, carteira e saldo, e envia e cancela ordens pelo mesmo `OrdensService` usado pelo Home Broker. Valem para ele as mesmas reservas, regras de preço-tempo, locks e validações. Ele só não passa pela camada HTTP.

Um evento econômico **não altera o preço do ativo**. O preço só muda quando há negociação, conforme as [regras de mercado](../01-business/market-rules.md). O evento muda a **referência** que os agentes usam para decidir. A reação deles gera ordens e negociações, e é isso que move o preço.

## 2. Perfis

Os dois agentes são criados na primeira inicialização: `agente.conservador@simulador.local` e `agente.agressivo@simulador.local`.

- Cada um recebe R$ 10.000 e 200 ações de cada ativo, desde que o ativo tenha ações livres.
- A senha é aleatória; ninguém faz login com eles.

| | Conservador | Agressivo |
| --- | --- | --- |
| Intervalo entre rodadas | 8 s | 4 s |
| Objetivo | Fornecer liquidez perto do preço justo | Aproveitar movimentos de preço |
| Compra | Oferta 1% abaixo da referência, de 1 a 3 ações | Quando o preço sobe: compra na melhor venda, de 5 a 15 ações |
| Venda | Oferta 1% acima da referência, de 1 a 3 ações | Quando o preço cai: vende na melhor compra, de 5 a 15 ações |
| Ofertas no livro | Mantém. Cancela e recoloca se ficarem mais de 1,5% longe do novo alvo | Não mantém. Cancela o que não executou na hora |
| Sinal usado | Só a referência | Desvio de pelo menos 2% entre preço atual e referência; sem isso, tendência de pelo menos 1% nas últimas negociações |

Os intervalos são configuráveis em `simulacao.agentes.intervalo.*`. Capital e ações iniciais, em `simulacao.agentes.capital-inicial` e `simulacao.agentes.acoes-iniciais`.

## 3. Rodada de um agente

```mermaid
sequenceDiagram
    participant A as AgendadorAgentes
    participant S as AgentesService
    participant E as Estratégia
    participant O as OrdensService
    participant DB as PostgreSQL
    A->>S: executarRodada(agente), a cada 8 s ou 4 s
    S->>DB: lê saldo, ações, ordens abertas, livro e últimas 6 negociações de cada ativo
    S->>E: decidir(cenário, por ativo)
    E-->>S: enviar ou cancelar ordens, cada decisão com o motivo
    S->>O: registrar ou cancelar, com as mesmas regras de um humano
    O->>DB: reserva, Matching Engine e negociação
    S->>DB: grava a atividade (ação, resultado e motivo)
    S->>S: aproxima a referência 3% do preço atual
```

- **Correlação.** Cada rodada recebe um `correlacaoId` `AGENTE-<id>-…`. Assim, as ordens do agente aparecem nos logs `mercado.ordens` ligadas à rodada que as criou.
- **Atividades.** Toda decisão fica em `atividade_agente`, com o resultado (`EXECUTADA`, `PARCIAL`, `PENDENTE`, `CANCELADA` ou `RECUSADA`) e o motivo em texto. Por exemplo: "Oferta de compra 1% abaixo da referência de R$ 50,00". A tela **Agentes e Eventos** mostra essa lista.
- **Retomada após reinício.** Iniciar ou parar um agente grava `agente.executando`. Ao subir, o backend reagenda quem estava em execução.

## 4. Preço de referência

`ReferenciaMercado` guarda, para cada ativo, o preço que os agentes consideram justo:

- começa igual ao preço atual;
- a cada rodada, chega 3% mais perto do preço atual, para acompanhar o mercado devagar;
- um evento de queda de X% multiplica a referência por `(1 - X/100)`.

A diferença entre a referência e o preço atual aparece em `GET /api/simulacao/referencias` e na tela **Agentes e Eventos**.

## 5. Propagação de um evento

Exemplo: queda de 10% em TEC3, que está a R$ 50,00.

| Passo | O que acontece | Onde ver |
| --- | --- | --- |
| 1 | `POST /api/simulacao/eventos` grava o evento em `evento_economico` e baixa a referência de R$ 50,00 para R$ 45,00 | Resposta 201; lista de eventos |
| 2 | Depois do commit, o WebSocket envia `EVENTO_ECONOMICO` a todos os clientes | Notificação no Home Broker |
| 3 | Na próxima rodada, o conservador cancela as ofertas em torno de R$ 50 e passa a cotar R$ 44,55 na compra e R$ 45,45 na venda | Atividades com motivo "distante do novo alvo" |
| 4 | O agressivo vê um desvio de -10% e vende na melhor oferta de compra do livro | Atividade `VENDA` com motivo de queda |
| 5 | As negociações executam a preços menores, e o preço atual cai | `MERCADO_ATUALIZADO` para todos; gráfico do Mercado |
| 6 | Com o preço caindo e a referência acompanhando, o desvio diminui e o mercado se acomoda num novo patamar | Referências na tela de simulação |

Humanos conectados recebem a notificação e veem o livro e o preço mudarem em tempo real. Eles podem aproveitar a queda com as próprias ordens.

## 6. Testes

| Teste | O que verifica |
| --- | --- |
| `EstrategiasAgentesTest` (8 testes) | Mesmo mercado, comportamentos diferentes. O conservador mantém ofertas perto do alvo e as reposiciona quando a referência cai. O agressivo vende contra a melhor compra na queda, dá prioridade à referência sobre a tendência, compra quando os negócios sobem, não deixa ordens paradas e não opera sem contraparte ou sem recursos |
| `AgentesTest` | Os dois agentes operam com estratégias diferentes e reagem a um evento econômico. A simulação exige autenticação |
| `AgendamentoAgentesTest` | Um agente iniciado opera sozinho até ser parado |

## 7. Limites

- Só há o evento de queda de preço (`QUEDA_DE_PRECO`), com variação de 1% a 50%.
- A referência fica em memória. Depois de um reinício, ela volta a ser o preço atual, enquanto eventos e atividades continuam no banco.
- O perfil "Moderado", citado em [Ativos e investidores](../01-business/assets-and-investors.md), não foi implementado. Os dois perfis existentes bastam para mostrar liquidez e reação a eventos.
