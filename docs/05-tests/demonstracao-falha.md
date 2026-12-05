# FAULT-002 — Demonstração de falha e recuperação

Roteiro da falha controlada que será demonstrada na apresentação, conforme a
[issue #52](https://github.com/nataliassantoz/Distributed-Stock-Exchange-Simulator/issues/52).
Ele exercita a detecção de desconexão ([#46](https://github.com/nataliassantoz/Distributed-Stock-Exchange-Simulator/issues/46))
e a reconexão com recuperação de estado ([#47](https://github.com/nataliassantoz/Distributed-Stock-Exchange-Simulator/issues/47)),
cobrindo o requisito **R11**.

## Falhas escolhidas

| Cenário | Como provocar | O que demonstra |
| --- | --- | --- |
| A. Investidor perde a internet | DevTools → Network → **Offline** | A ordem continua valendo e pode ser executada com o investidor desconectado |
| B. Servidor cai e volta | `docker stop` e `docker start` do backend | O cliente detecta a queda, reconecta sozinho e recupera o estado do banco |

## Como o sistema reage

- **Servidor:** registra cada conexão em `conexao_cliente`, com o motivo do encerramento.
  - Envia um ping a cada 10 s e encerra, com o código 4000, a conexão que passar 30 s sem responder.
  - Os motivos registrados são `ENCERRADA_PELO_CLIENTE`, `QUEDA_DE_REDE`, `SEM_RESPOSTA`, `SESSAO_INVALIDA`, `ERRO` e `REINICIO_SERVIDOR`.
- **Home Broker:** mostra a faixa "Conexão com o servidor perdida" ou "Você está sem internet", com o tempo desconectado e a próxima tentativa.
  - Tenta reconectar com espera crescente, de 1 s até 15 s.
  - Ao reconectar, consulta `GET /api/conexoes/recuperacao` e substitui saldo e carteira pelos dados do banco.
  - Exibe a notificação "Conexão restabelecida" com o resumo do estado recuperado e das negociações feitas durante a desconexão.
- **Envio de ordem:** cada ordem leva uma chave `Idempotency-Key`. Se a resposta se perder, reenviar a mesma ordem devolve a ordem já registrada, sem duplicar.

## Preparação

1. Suba o banco e o backend: em `backend/`, rode `docker compose --profile app up -d --build`.
2. Suba o Home Broker: em `frontend/homebroker/`, rode `npm run dev`.
3. Abra `http://localhost:5173` em **dois perfis de navegador** (por exemplo, uma janela normal e uma privada):
   - **Investidor A:** comprador, com saldo de pelo menos R$ 150,00;
   - **Investidor B:** vendedor, com pelo menos 5 ações do ativo usado.
4. Confira que os agentes automatizados estão parados na tela "Agentes e Eventos", para que não interfiram no livro.
5. Escolha um preço abaixo das ofertas de venda do livro, para que a compra fique pendente. O exemplo usa PETR4 a R$ 30,00.

## Cenário A — Investidor perde a internet

| Passo | Ação | Resultado esperado |
| --- | --- | --- |
| 1 | A envia compra de 5 PETR4 a R$ 30,00 | Ordem registrada como **Pendente**; R$ 150,00 reservados |
| 2 | No DevTools de A, marque **Offline** | Faixa "Você está sem internet há N s" e aviso de que as ordens registradas continuam valendo |
| 3 | B envia venda de 3 PETR4 a R$ 30,00 | Negócio de 3 ações executado com A, mesmo desconectado |
| 4 | No banco, consulte a última conexão de A | Conexão encerrada e motivo registrado |
| 5 | No DevTools de A, volte para **No throttling** | Faixa some; notificação "Conexão restabelecida" com o saldo disponível, 1 ordem pendente e "1 negociação foi executada (3 ações)" |
| 6 | A abre Minhas Ordens e Carteira | Ordem com 3 executadas e 2 restantes; 3 PETR4 na carteira; R$ 60,00 ainda reservados |

Consulta do passo 4 (dentro de `docker compose exec postgres psql -U stock_user -d stock_exchange`):

```sql
select id, motivo, codigo_fechamento, conectada_em, desconectada_em
from conexao_cliente where usuario_id = ID_A order by id desc limit 3;
```

## Cenário B — Servidor cai e volta

| Passo | Ação | Resultado esperado |
| --- | --- | --- |
| 1 | Com A conectado e a ordem ainda pendente, rode `docker stop backend-backend-1` | Faixa "Conexão com o servidor perdida", com contagem regressiva e número da tentativa |
| 2 | Aguarde de 20 a 30 s | O cliente continua tentando, com espera crescente, sem travar a tela |
| 3 | Rode `docker start backend-backend-1` | Em até 15 s o cliente reconecta sozinho, sem novo login (sessão persistida no banco) |
| 4 | Observe a notificação | "Conexão restabelecida" com o mesmo saldo, carteira e ordem pendente de antes da queda |
| 5 | B vende as 2 ações restantes a R$ 30,00 | A recebe "Ordem executada" em tempo real, provando que o livro foi reconstruído do banco |
| 6 | Consulte `conexao_cliente` | As conexões derrubadas aparecem como `REINICIO_SERVIDOR` (código 1012) |

## Registro da execução

Execução de validação em 05/12/2026, com Docker e PostgreSQL:

| Etapa | Observado |
| --- | --- |
| Ordem antes da falha | Compra de 5 PETR4 a R$ 30,00, pendente, com chave de envio gravada |
| Cliente offline | Faixa "Você está sem internet"; conexão encerrada no servidor |
| Execução durante a desconexão | Venda de 3 a R$ 30,00 casou com a ordem; 2 restantes |
| Volta da rede | "Estado recuperado: saldo disponível de R$ 1.115,50, 1 ativo na carteira, 1 ordem pendente. Enquanto você estava desconectado, 1 negociação foi executada (3 ações)." |
| `docker stop` | "Conexão com o servidor perdida há 43 s… nova tentativa em 2 s (tentativa 6)" |
| `docker start` | Reconexão automática; estado recuperado igual ao anterior e "nenhuma negociação sua ocorreu enquanto você estava desconectado" |
| Banco | Conexões registradas com `ENCERRADA_PELO_CLIENTE` (1000) e `REINICIO_SERVIDOR` (1012) |

O cenário A foi executado uma vez. O cenário B foi reproduzido três vezes (dois rebuilds do backend e um `docker stop`/`docker start`), sempre com reconexão automática e estado recuperado. Repita os dois antes da apresentação, conforme a issue.

## Testes automatizados relacionados

`RecuperacaoFalhasTest` cobre o mesmo comportamento sem intervenção manual:

| Cenário | Resultado esperado |
| --- | --- |
| Cliente fecha a conexão | `ENCERRADA_PELO_CLIENTE`, código 1000 |
| Conexão cai sem aviso | `QUEDA_DE_REDE`, código 1006 |
| Cliente para de responder ao ping | `SEM_RESPOSTA`, código 4000; quem responde não é derrubado |
| Conexões abertas antes de um reinício | Encerradas como `REINICIO_SERVIDOR` |
| Compra de 10 a R$ 100; queda; venda de 4 durante a queda; reconexão | Recuperação com caixa de R$ 1.600, R$ 600 reservados, 4 ações, 6 pendentes e 1 negociação desde a desconexão |
| Mesma ordem reenviada com a mesma chave, inclusive 5 vezes em paralelo | Uma única ordem criada; chave com outro conteúdo é recusada (409) |

## Dicas para a apresentação

- Deixe o DevTools de A aberto na aba Network antes de começar.
- Mantenha o terminal com os comandos `docker stop` e `docker start` já digitados.
- Se algo sair do esperado, recarregue a página de A: o estado vem sempre do banco.
