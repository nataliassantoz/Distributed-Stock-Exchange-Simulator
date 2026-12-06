# Home Broker

Interface web do investidor, em Vue 3 com Vue Router, Pinia, Axios, Vite e Tailwind CSS.

Para subir o sistema completo, siga o [guia de execução](../../docs/00-getting-started/setup-and-run.md). Com Docker, o Home Broker fica em `http://localhost:8081`, servido pelo Nginx.

## Desenvolvimento

Com o banco e o backend rodando (Docker ou IDE) em `localhost:8080`:

```bash
npm install
npm run dev
```

Acesse `http://localhost:5173`. O Vite encaminha `/api`, `/ordens`, `/mercado` e `/ws` para o backend, então o navegador usa uma origem só, como em produção.

## Build e imagem

```bash
npm run build
docker build -t stock-exchange-frontend .
```

Normalmente a imagem é construída pelo `docker compose --profile app up --build`, em `backend/`.

| Arquivo | Papel |
| --- | --- |
| `Dockerfile` | Build com Node 22 e execução com `nginx-unprivileged` |
| `nginx/default.conf` | Cabeçalhos de segurança e rotas. `/ordens` e `/mercado` devolvem a tela quando o navegador pede HTML e a API nos demais casos |
| `nginx/proxy-backend.conf` | Cabeçalhos comuns do proxy (host, IP de origem e upgrade do WebSocket) |

## Organização

| Pasta | Conteúdo |
| --- | --- |
| `src/views` | Telas: início, login, cadastro, menu, mercado, enviar ordem, minhas ordens, carteira, agentes e eventos, monitor |
| `src/components` | Livro de ofertas, rastreamento de ordem, notificações, status da conexão e barra superior |
| `src/services` | Chamadas à API (`api.js` cuida do CSRF e dos erros) e o cliente WebSocket com reconexão (`mercadoTempoReal.js`) |
| `src/stores` | Estado com Pinia: autenticação, carteira, livro, ordens, notificações e simulação |

## Tempo real e reconexão

- **Conexão.** O cliente abre `/ws/mercado` depois do login. A sessão vai no cookie `SESSION` (`HttpOnly`); o JavaScript nunca vê o id da sessão.
- **Queda.** A faixa de status mostra o problema e o cliente tenta reconectar, com espera de 1 s a 15 s.
- **Reconexão.** Ao reconectar, chama `GET /api/conexoes/recuperacao` e substitui saldo, carteira e ordens pelo estado oficial do banco.
- **Envio de ordem.** Cada ordem leva uma `Idempotency-Key`, para que um reenvio não a duplique.
