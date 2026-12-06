# Collection Bruno — Stock Exchange

1. Inicie a API conforme o [README do backend](../README.md).
2. No Bruno, use **Open Collection** e selecione `backend/bruno`.
3. Selecione o ambiente **Local** e mantenha os cookies habilitados.
4. Escolha `investidorEmail`, `senha` e `nome` no ambiente **Local** ou
   preencha esses dados diretamente no corpo das requisições. Para uma
   conta nova, execute **Cadastrar usuario** e depois **Login** com o
   mesmo e-mail e senha. Para uma conta existente, execute **Login**.

O Bruno guarda o cookie `JSESSIONID`. Antes de cadastro, login, compra, venda
e logout, a coleção consulta `GET /api/auth/csrf` e aplica o cabeçalho que a
API retorna. Abra as requisições de CSRF separadamente para diagnóstico.

Com a CLI do Bruno, execute o fluxo de cadastro e login a partir desta pasta.

```bash
bru run autenticacao --env Local
```

As respostas da API usam o envelope `cdRetorno`, `msgTecnica`, `msgUsuario` e `dados`.
Os campos do resultado ficam em `dados`, incluindo `dados.token` no CSRF,
`dados.idSessao` no login e `dados.erros` em erros de validação.
A consulta `GET /api/ativos?nome=petro&codigo=4` retorna a lista em `dados`.

## Sessões ativas

Após o login, use a pasta [`session`](session/README.md) para consultar a
sessão atual, listar as sessões, fazer logout e confirmar o bloqueio
de acesso após o logout.

## Investidores conectados

A pasta [`investidores`](investidores/README.md) reutiliza a sessão autenticada
pelo cookie `JSESSIONID`. Após o login, execute suas duas requisições na ordem para
consultar a sessão atual e listar os investidores conectados ao mercado.

## Registro de ordens e Livro de Ofertas

A pasta [`ordens`](ordens/README.md) usa a sessão autenticada no Bruno.
Configure `ordemAtivoId` no ambiente **Local** com um ativo existente. Registre compras e vendas e execute **Consultar livro de ofertas** para ver
as filas ordenadas do ativo.

## Notificações de mercado em tempo real

A pasta [tempo-real](tempo-real/README.md) contém duas conexões WebSocket
para observar o mesmo evento e conferir o estado atualizado pela API.
