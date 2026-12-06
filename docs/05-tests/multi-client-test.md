# TEST-001 — Sessões e ordens com dois clientes

Valida R1 (múltiplos clientes) e R5 (registro de ordens), conforme a
[issue #18](https://github.com/nataliassantoz/Distributed-Stock-Exchange-Simulator/issues/18).

## Roteiro manual

1. Inicie a API e um PostgreSQL de desenvolvimento conforme o
   [README do backend](../../backend/README.md). Use dados de teste.
2. Abra `http://localhost:8080/api/auth/csrf` em dois navegadores ou
   perfis independentes. Também funciona com uma janela normal e uma privada.
   Use o mesmo endereço em ambos. Abas do mesmo perfil compartilham cookies.
3. Abra o console das ferramentas de desenvolvedor nos dois clientes e
   execute a função abaixo. Ela usa os cookies do navegador e obtém o CSRF
   da sessão atual antes de cada POST.

```js
async function api(caminho, corpo) {
  if (corpo === undefined) {
    const resposta = await fetch(caminho);
    return { http: resposta.status, ...(await resposta.json()) };
  }

  const csrf = await fetch('/api/auth/csrf');
  if (!csrf.ok) throw new Error('Falha ao obter CSRF: HTTP ' + csrf.status);
  const { dados } = await csrf.json();
  const resposta = await fetch(caminho, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', [dados.headerName]: dados.token },
    body: JSON.stringify(corpo),
  });
  return { http: resposta.status, ...(await resposta.json()) };
}
```

4. Cadastre e autentique um investidor em cada console. Use `A` no
   primeiro e `B` no segundo. Escolha e-mails inéditos se repetir o roteiro.

```js
const cliente = 'A';
const credenciais = {
  email: 'test18-' + cliente.toLowerCase() + '@example.com',
  senha: 'Teste18local!',
};
const cadastro = await api('/api/auth/cadastro', { nome: 'Cliente ' + cliente, ...credenciais });
console.log('Cadastro', cadastro.http, cadastro.dados?.id);
const login = await api('/api/auth/login', credenciais);
console.log('Login', login.http, login.dados?.usuario.id);
const sessaoAntes = await api('/api/sessoes/atual');
console.log('Sessão inicial', sessaoAntes.http, sessaoAntes.dados?.idUsuario);
```

   Confirme cadastro `201`, login e sessão `200`, e IDs de usuário distintos.
   Compare localmente os `dados.idSessao` dos clientes, que devem ser diferentes.
   Preserve o sigilo desses valores nas capturas.

5. No terminal em `backend/`, entre no banco com
   `docker compose exec postgres psql -U stock_user -d stock_exchange`.
   Crie um ativo de teste e prepare os recursos dos investidores recém-criados.
   Substitua `ID_A` e `ID_B` pelos IDs do login. O ticker deve ser inédito.

```sql
INSERT INTO ativo (ticker, nome, preco_inicial, preco_atual, quantidade_total)
VALUES ('TST18', 'Ativo TEST-001', 12.00, 12.00, 1000)
RETURNING id;

UPDATE usuario SET saldo_caixa = 100.00 WHERE id = ID_A;
INSERT INTO posicao (usuario_id, ativo_id, quantidade)
VALUES (ID_B, ID_ATIVO, 10);
```

6. Prepare a chamada abaixo nos dois consoles, usando o ID retornado pelo
   `INSERT` no lugar de `ID_ATIVO`. Execute as duas chamadas quase
   simultaneamente. Cada resposta deve ser `201`, com ID de ordem distinto,
   status `PENDENTE` e o campo `investidor` igual ao ID do login local.

```js
const ordem = await api('/ordens', {
  ativo: ID_ATIVO,
  tipo: cliente === 'A' ? 'COMPRA' : 'VENDA',
  quantidade: 2,
  preco: cliente === 'A' ? 12 : 13,
});
console.log('Ordem', ordem.http, ordem.dados);
```

7. Em cada console, confira se a sessão continua ativa e se a identidade
   continua vinculada ao investidor daquele navegador.

```js
const sessaoDepois = await api('/api/sessoes/atual');
const identidade = await api('/api/auth/me');
console.log('Sessão atual', sessaoDepois.http, sessaoDepois.dados?.idUsuario);
console.log('Sessão preservada', sessaoDepois.dados?.idSessao === sessaoAntes.dados?.idSessao);
console.log('Identidade atual', identidade.http, identidade.dados?.id);
```

8. No PostgreSQL, substitua `ID_ORDEM_A` e `ID_ORDEM_B` pelos IDs
   retornados pela API. Confirme duas linhas com os investidores corretos,
   o mesmo ativo, quantidade restante `2`, status `PENDENTE` e reserva ativa.

```sql
SELECT o.id, o.usuario_id, a.ticker, o.tipo, o.quantidade_restante,
       o.preco_limite, o.status, o.reserva_ativa
FROM ordem o
JOIN ativo a ON a.id = o.ativo_id
WHERE o.id IN (ID_ORDEM_A, ID_ORDEM_B)
ORDER BY o.id;
```

## Evidências da execução

Execução de 30/11/2026 no commit `016eed4`, com PostgreSQL 17 descartável
e dois perfis isolados do Brave em modo headless. Os dois POSTs foram
disparados em paralelo por um controlador temporário do navegador.
As capturas mostram as respostas da API com os identificadores de sessão
omitidos. Os identificadores eram distintos entre os perfis e permaneceram
iguais dentro de cada perfil antes e depois do envio.

| Cliente | Usuário | Login | Sessão antes e depois | Ordem | Captura |
| --- | ---: | ---: | --- | --- | --- |
| A | 1 | 200 | 200 / 200 | 201 · ID 1 · Compra | [Cliente A](evidencias/test-001/cliente-a.png) |
| B | 2 | 200 | 200 / 200 | 201 · ID 2 · Venda | [Cliente B](evidencias/test-001/cliente-b.png) |

A consulta ao PostgreSQL retornou as duas ordens.

| Ordem | Usuário | Ativo | Tipo | Quantidade restante | Preço-limite | Status | Reserva ativa |
| ---: | ---: | --- | --- | ---: | ---: | --- | --- |
| 1 | 1 | TST18 | COMPRA | 2 | 12,00 | PENDENTE | Sim |
| 2 | 2 | TST18 | VENDA | 2 | 13,00 | PENDENTE | Sim |

O banco também confirmou R$ 24,00 de saldo reservado para A e duas ações
reservadas para B. As capturas e a consulta cobrem conexão simultânea,
independência das sessões, registro das ordens e persistência.
