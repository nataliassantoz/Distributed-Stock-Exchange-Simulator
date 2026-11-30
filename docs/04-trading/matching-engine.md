# Regras operacionais do Matching Engine (MATCH-001)

## Seleção de contraparte

1. Após validar a ordem entrante e reservar seus recursos, buscar ofertas do mesmo ativo e do lado oposto. Considerar somente ordens `PENDENTE` com reserva ativa, quantidade restante positiva e sequência de chegada anterior à da ordem entrante.
2. Para uma compra entrante, percorrer as vendas do menor para o maior preço. Para uma venda entrante, percorrer as compras do maior para o menor preço. Em ambos os casos, desempatar pela menor `sequencia_chegada`.
3. Parar ao encontrar um preço incompatível (`limite da compra < limite da venda`) ou ao esgotar as ofertas. Se uma oferta compatível pertencer ao investidor da ordem entrante, preservá-la no livro e continuar a busca.
4. Negociar com a primeira contraparte elegível. O preço é o limite da ordem que já estava no livro e a quantidade é o menor saldo de quantidade entre as duas ordens. Repetir a busca enquanto a ordem entrante tiver quantidade restante.

## Execução e reservas

- Registrar cada negócio com identificador único, IDs das ordens, ativo, quantidade e preço. Atualizar o preço atual do ativo para o preço desse negócio.
- Debitar do comprador e creditar ao vendedor o valor negociado. Transferir as ações da carteira do vendedor para a do comprador e liberar ao comprador a diferença entre o limite reservado e o preço executado sobre a quantidade negociada.
- Reduzir a quantidade restante das duas ordens. Uma ordem com quantidade restante mantém o status `PENDENTE`, o preço, a sequência e a reserva correspondente ao restante. Ao zerar a quantidade, registrar a execução total, encerrar a reserva e retirar a ordem do livro, preservando seu histórico.
- Se a busca terminar com quantidade pendente na ordem entrante, manter essa quantidade no livro com a reserva correspondente. Uma ordem futura poderá executá-la.

## Concorrência

Selecionar e revalidar as contrapartes sob o bloqueio do ativo, conforme a ordem de bloqueios do [Livro de Ofertas](order-book.md#inserção). Em cada negócio, confirmar em conjunto as alterações nas ordens, nos saldos, nas reservas, nas carteiras e no preço do ativo, junto com o registro da negociação. Em caso de falha, desfazer essas alterações conforme o [modelo de consistência](../02-architecture/consistency-model.md).

## Cenários de aceite

| Cenário | Resultado esperado |
| --- | --- |
| Compra a R$ 100 encontra vendas a R$ 95 e R$ 96 | Executa primeiro a R$ 95. Se sobrar quantidade, pode executar a R$ 96. |
| Venda a R$ 95 encontra compras a R$ 98 e R$ 100 | Executa primeiro a R$ 100. |
| Duas ofertas elegíveis com o mesmo preço | A menor sequência de chegada tem prioridade. |
| Compra de 10 ações a R$ 100 encontra uma venda de 4 a R$ 100 | Executa 4 ações. A compra mantém 6 ações pendentes e R$ 600 reservados. |
| Compra a R$ 100 encontra venda própria a R$ 95 e venda de outro investidor a R$ 96 | Executa a R$ 96 e mantém a venda própria no livro. |
| Compra a R$ 94 encontra vendas a partir de R$ 95 | A compra fica pendente com a reserva integral. |
| Falha durante a atualização da carteira | Nenhuma alteração do negócio é confirmada. |

[Regras de mercado](../01-business/market-rules.md#7-execução-de-ordens-matching)
