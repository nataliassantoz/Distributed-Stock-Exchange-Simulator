# Livro de Ofertas — BOOK-001

O Livro de Ofertas atende ao requisito R6. Ele organiza as ordens limitadas
abertas de cada ativo e fornece ao Matching Engine a fila de cada lado.
Esta especificação cobre admissão, consulta, atualização e remoção de ofertas.
A execução de negócios e a publicação de atualizações em tempo real ficam
para as etapas correspondentes.

Referências do projeto: [regras de mercado](../01-business/market-rules.md#7-execução-de-ordens-matching),
[arquitetura](../02-architecture/architecture-diagram.md),
[consistência](../02-architecture/consistency-model.md),
[recuperação](../02-architecture/fault-tolerance.md) e [DER](../03-database/der.md).

## Estrutura e ordenação

O livro é uma visão lógica da tabela `ordem` no PostgreSQL. Cada ativo tem
duas filas independentes, identificadas por `ativo_id` e `tipo`. Uma ordem
pertence à fila quando está confirmada, com status `PENDENTE`, quantidade
restante positiva e reserva ativa.

Cada oferta contém o ID da ordem, o ID do investidor, o ativo, o lado, o
preço-limite, a quantidade original, a quantidade restante e a sequência
de admissão. Use `NUMERIC(19,2)` / `BigDecimal` para preços e inteiros para
quantidades. A data de criação serve para auditoria.

| Lado | Primeiro critério | Segundo critério |
| --- | --- | --- |
| Compra | Maior preço-limite | Menor sequência de admissão |
| Venda | Menor preço-limite | Menor sequência de admissão |

A sequência de admissão (`sequencia_chegada` no DER) é um inteiro de 64 bits,
único e crescente por ativo, compartilhado pelos dois lados. O servidor a
atribui ao admitir a ordem validada, na seção serializada daquele ativo.
Assim, em um empate de preço, a prioridade segue a ordem de admissão
definida pelo servidor, inclusive para requisições simultâneas.

O backend de ORDER-001 já grava preço, quantidade restante, data e reserva,
mas ainda precisa persistir a sequência. Na migração, atribuir as sequências
por ativo aos registros já existentes na ordem de `criada_em ASC, id ASC` e
iniciar o contador de cada ativo acima da maior sequência atribuída. Ordens
legadas sem reserva permanecem no histórico. A regra de elegibilidade
impede sua entrada automática no livro.

## Inserção

1. Validar o investidor autenticado, o ativo existente, o lado, o preço-limite
   positivo com até duas casas decimais e a quantidade inteira positiva.
2. Em uma transação, bloquear o registro do ativo para serializar as mutações
   do livro inclusive entre instâncias do backend. Adquirir esse bloqueio
   antes dos bloqueios de investidores e posições. Se a operação precisar
   de vários investidores, bloqueá-los em ordem crescente de ID.
3. Verificar recursos disponíveis. Para compra, reservar quantidade vezes
   preço-limite em caixa. Para venda, reservar a quantidade na posição.
   Rejeitar quando os recursos forem insuficientes.
4. Atribuir a próxima sequência do ativo e gravar a ordem com status
   `PENDENTE`, reserva ativa e quantidade restante igual à original. O
   contador deve ser persistido e atualizado sob o mesmo bloqueio.
5. Confirmar a transação. A ordem passa a aparecer nas consultas após o
   commit. Se a operação falhar, desfazer a gravação e a reserva juntas.

## Consulta

Filtrar por ativo e lado e aplicar os mesmos critérios de elegibilidade
e ordenação em todas as consultas. A primeira ordem de compra fornece o
*best bid* e a primeira ordem de venda fornece o *best ask*. Um lado sem
ordens elegíveis retorna ausência de oferta. Esses preços representam
ordens abertas. O preço atual do ativo continua seguindo a última negociação
ou o preço inicial.

Para obter as duas pontas numa única visão do mercado, ler ambos os lados
no mesmo snapshot. O Matching Engine deve ler suas candidatas sob o bloqueio
do ativo e revalidar a elegibilidade antes de atualizar as ordens. O motor
identifica a ordem entrante pelo ID e aplica as regras de contraparte e de
preço da ordem que já estava no livro.

## Atualização, remoção e recuperação

- **Execução parcial.** Reduzir a quantidade restante e ajustar a reserva na
  mesma transação do negócio. A ordem conserva preço e sequência e continua
  `PENDENTE` enquanto houver quantidade aberta.
- **Execução total.** Zerar a quantidade restante, encerrar a reserva e
  marcar a ordem como executada. Ela deixa de aparecer no livro e permanece
  no histórico.
- **Cancelamento.** Validar que a ordem pertence ao investidor e ainda está
  aberta. Sob o bloqueio do ativo, liberar os recursos referentes à quantidade
  restante, desativar a reserva e marcar a ordem como `CANCELADA`. Preservar
  no histórico a quantidade que ficou sem execução. Uma repetição do
  cancelamento deve deixar os recursos como estão.
- **Reinício.** Consultar as ordens confirmadas com os mesmos filtros e
  critérios de ordenação. A sequência e a quantidade restante persistidas
  reproduzem a fila e a prioridade. Consultar o livro ou reconstruir uma
  futura projeção em memória dispensa qualquer nova reserva.

## Validação manual

Com o PostgreSQL de desenvolvimento em execução, abra o console a partir
de `backend/`:

```bash
docker compose exec postgres psql -U stock_user -d stock_exchange
```

Cole o SQL abaixo no console. Ele usa dados fictícios em uma CTE e
pode ser repetido sem gravar na tabela de ordens. João e Maria representam
duas compras de mesmo preço, Pedro e Ana duas vendas de mesmo preço.
A coluna `posicao` mostra a prioridade de cada oferta dentro do seu lado.

```sql
WITH ofertas (id, ativo_id, tipo, preco_limite, sequencia_chegada,
              quantidade_restante, status, reserva_ativa) AS (
    VALUES
        (1, 10, 'COMPRA', 100.00, 1, 10, 'PENDENTE', TRUE),
        (2, 10, 'COMPRA', 100.00, 2,  5, 'PENDENTE', TRUE),
        (3, 10, 'VENDA',  105.00, 3,  6, 'PENDENTE', TRUE),
        (4, 10, 'VENDA',  105.00, 4,  4, 'PENDENTE', TRUE),
        (5, 10, 'COMPRA',  99.00, 5,  3, 'PENDENTE', TRUE),
        (6, 10, 'VENDA',  106.00, 6,  2, 'PENDENTE', TRUE),
        (7, 20, 'COMPRA', 110.00, 1,  9, 'PENDENTE', TRUE),
        (8, 10, 'COMPRA', 120.00, 7,  8, 'CANCELADA', FALSE),
        (9, 10, 'VENDA',   90.00, 8,  0, 'EXECUTADA', FALSE),
        (10, 10, 'VENDA',  80.00, 9,  4, 'PENDENTE', FALSE)
),
fila AS (
    SELECT tipo, id, preco_limite, quantidade_restante,
           ROW_NUMBER() OVER (
               PARTITION BY tipo
               ORDER BY CASE WHEN tipo = 'COMPRA' THEN preco_limite END DESC,
                        CASE WHEN tipo = 'VENDA' THEN preco_limite END ASC,
                        sequencia_chegada ASC
           ) AS posicao
    FROM ofertas
    WHERE ativo_id = 10
      AND status = 'PENDENTE'
      AND quantidade_restante > 0
      AND reserva_ativa
)
SELECT * FROM fila ORDER BY tipo, posicao;
```

| Alteração nos dados fictícios | Resultado esperado |
| --- | --- |
| Nenhuma | Compras em ordem `1, 2, 5`. Vendas em ordem `3, 4, 6`. Melhor compra a 100,00 e melhor venda a 105,00. |
| Alterar o preço da compra 5 para 101,00 e o da venda 6 para 104,00 | As ordens 5 e 6 passam à frente das suas filas, apesar da sequência maior. |
| Restaurar os preços e reduzir a quantidade restante da ordem 1 de 10 para 4 | A ordem 1 continua na primeira posição, agora com quantidade 4. |
| Marcar a ordem 1 como `CANCELADA` com reserva inativa e a 3 como `EXECUTADA` com quantidade zero e reserva inativa | As ordens 2 e 4 passam à primeira posição de seus lados. |
| Consultar o ativo 20 | Apenas a compra 7 aparece. A melhor venda está ausente. |
| Reordenar as linhas do `VALUES` mantendo os dados | A prioridade permanece idêntica, como em uma releitura das ordens persistidas. |

Na revisão dos fluxos, simule também dois envios simultâneos de mesmo preço
para o mesmo ativo. A primeira admissão confirmada deve ter a menor sequência.
Se uma transação falhar, sua ordem e sua reserva devem ficar ausentes.
Esses cenários verificam o contrato de escrita quando a integração do livro
for implementada. O SQL acima verifica a consulta e a prioridade.

Os seis casos da tabela foram executados no PostgreSQL 17 e retornaram
as filas e quantidades esperadas.
