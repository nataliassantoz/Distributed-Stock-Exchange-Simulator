# Registro de ordens — ORDER-001

Abra `backend/bruno` no Bruno, selecione **Local** e mantenha os cookies
habilitados. Inicie a API conforme o [README do backend](../../README.md).

Antes de executar, configure `ordemAtivoId` no ambiente **Local** com o ID de um
ativo existente (valor inicial: `1`). O ID aparece no campo `id` de
`GET /api/ativos`; também é possível consultar o banco de desenvolvimento:

```sql
SELECT id, ticker, nome FROM ativo ORDER BY id;
```

Se o banco estiver vazio, crie um ativo de teste:

```sql
INSERT INTO ativo (ticker, nome, preco_inicial, preco_atual, quantidade_total)
VALUES ('ORD17', 'Ativo de teste', 20.00, 20.00, 1000);
```

Após o login na pasta **autenticacao**, mantenha o envio automático de
cookies habilitado e use o mesmo `baseUrl` para as ordens. Abra **Registrar
compra** ou **Registrar venda** e clique em **Send**. Cada requisição consulta
`GET /api/auth/csrf` com o cookie da sessão atual e preenche o cabeçalho com
o nome e o token retornados pela API.

A requisição **Renovar CSRF apos login** também pode ser executada separadamente
para diagnóstico. O fluxo de ordens chama essa requisição automaticamente.

Os testes esperam `201`, status `PENDENTE` e comparam a ordem retornada
com o JSON enviado. Preço e quantidade podem ser alterados no corpo.
Para os valores iniciais das requisições, configure o investidor com pelo
menos R$ 125,00 de saldo disponível e 10 ações disponíveis do ativo.
Com recursos insuficientes, a API retorna `409`. A ausência de sessão
autenticada retorna `401` quando o CSRF é válido.

Em caso de sucesso, o Bruno salva os IDs em `ordemCompraId` e `ordemVendaId`.
Abra **Consultar livro de ofertas** para conferir se os IDs aparecem em
`dados.compras` e `dados.vendas`. Essa consulta usa o cookie da sessão.
O primeiro item de cada fila tem o melhor preço de seu lado.

Veja o [cenário de ordenação com cinco envios](../../../docs/04-trading/order-book.md#validação-manual-pela-api)
para verificar também o desempate por chegada.

## Cancelar uma ordem — BOOK-003

Depois de registrar uma compra, execute **Cancelar ordem** com a mesma sessão.
A requisição usa `ordemCompraId` e renova o CSRF automaticamente. Os testes
esperam HTTP `200` e status `CANCELADA`, inclusive ao repetir a requisição.
Execute **Consultar livro de ofertas** novamente para conferir que o ID saiu
de `dados.compras` e que as demais ofertas continuam no livro.
