# SEC-001 e contêineres: segurança e execução em Docker

Evidências da [issue #48](https://github.com/nataliassantoz/Distributed-Stock-Exchange-Simulator/issues/48), que cobre o requisito **R14** (segurança), e do requisito **R15** (contêineres, ligado à [issue #9](https://github.com/nataliassantoz/Distributed-Stock-Exchange-Simulator/issues/9)).

## R14: um investidor só acessa e altera o que é dele

### Como a autorização é feita

- **O dono vem sempre da sessão.**
  - Nenhuma rota recebe o id do investidor pela URL ou pelo corpo.
  - Saldo, carteira, ordens, negociações, recuperação de estado e conexões usam o usuário autenticado (`/me`, `Principal`).
- **Ordens de outro investidor.**
  - Cancelar (`DELETE /ordens/{id}`) e rastrear (`GET /ordens/{id}/rastreamento`) comparam o dono da ordem com o usuário da sessão antes de qualquer alteração.
  - A tentativa recebe **404**, a mesma resposta de uma ordem inexistente. Assim, ninguém descobre quais ids pertencem a outros investidores.
  - A tentativa fica registrada como `ACESSO_NEGADO`.
- **Campos forjados são recusados.** O JSON é lido em modo estrito (`spring.jackson.deserialization.fail-on-unknown-properties`).
  - Uma ordem com `investidor`, `usuario`, `saldoCaixa` ou `status` no corpo recebe **400**, com a mensagem "O campo '…' não é aceito nesta operação".
  - Antes esses campos eram ignorados em silêncio. Agora a tentativa é rejeitada e registrada como `CAMPO_NAO_PERMITIDO`.
- **Saldo e carteira só mudam pela regra de negócio.**
  - Não há rota que altere saldo ou carteira diretamente; `PATCH /mercado/investidores/me/saldo` responde 405.
  - Vender ações que o investidor não tem é recusado com 409, sem tocar na posição de ninguém.
- **Tempo real isolado.** O WebSocket só envia `ORDEM_ATUALIZADA` às conexões do dono da ordem.

### Proteções da sessão

| Proteção | Como funciona |
| --- | --- |
| Sessão e CSRF | Cookie `SESSION` HttpOnly e `SameSite=Strict`, com o id trocado no login. Toda alteração exige o token CSRF; sem ele a resposta é 403, registrada como `CSRF_INVALIDO` |
| Id da sessão fora do JavaScript | O login e `/api/sessoes` devolvem só um identificador público (os 16 primeiros caracteres do SHA-256 do id). O id real fica apenas no cookie HttpOnly; o Home Broker grava no `localStorage` só a marca `authenticated` |
| Limite de tentativas de login | 5 senhas erradas seguidas para o mesmo e-mail em 15 min bloqueiam o login desse e-mail por 5 min, com resposta 429 e `Retry-After`. Configurável em `seguranca.login.*`; um login correto zera a contagem |
| Auditoria | Toda rejeição vai para o logger `mercado.seguranca` com usuário, recurso, operação e `correlacaoId`, e é contada na métrica `mercado.seguranca.bloqueios`, exibida no Monitor do Sistema. Senhas nunca são registradas |

### Evidência no Docker (06/12/2026)

O usuário 5 (vendedor de teste) tentou mexer na ordem 51, que pertence ao usuário 1. As requisições passaram pelo Nginx em `localhost:8081`:

| Tentativa | Resposta |
| --- | --- |
| Cancelar a ordem 51 | 404 "Ordem não encontrada"; ordem e reserva intactas |
| Rastrear a ordem 51 | 404 |
| Enviar ordem com `"investidor": 1` | 400 "O campo 'investidor' não é aceito nesta operação" |
| Enviar ordem sem token CSRF | 403 |
| 6 logins com senha errada para o mesmo e-mail | 5 x 401 e depois 429, com `Retry-After: 299` |

Log `mercado.seguranca` correspondente (campos principais):

```
ACESSO_NEGADO       usuarioId=5 recurso=ordem recursoId=51 operacao=cancelar donoId=1
ACESSO_NEGADO       usuarioId=5 recurso=ordem recursoId=51 operacao=rastrear donoId=1
CAMPO_NAO_PERMITIDO usuarioId=5 campo=investidor rota=/ordens
CSRF_INVALIDO       usuarioId=5 metodo=POST rota=/ordens
LOGIN_RECUSADO      email=ataque.demo@example.test falhasSeguidas=1 … 4
LOGIN_BLOQUEADO     email=ataque.demo@example.test falhasSeguidas=5
```

Para filtrar:

```bash
docker logs backend-backend-1 2>&1 | grep '"mercado.seguranca"'
```

### Testes automatizados

`SegurancaTest` usa dois investidores reais (Ana e Bruno), com sessão e CSRF:

| Cenário da issue | Verificação |
| --- | --- |
| 1. Operação legítima | Ana compra de Bruno; saldos e carteiras dos dois mudam corretamente. Bruno cancela a própria ordem (200) |
| 2. Saldo de outro usuário | Ordem com `investidor` ou `saldoCaixa` no corpo recebe 400; `PATCH` no saldo recebe 405; `/mercado/investidores/{idBruno}/saldo` recebe 404. O saldo de Bruno não muda |
| 3. Carteira de outro usuário | Ordem com `usuario` no corpo recebe 400; venda sem ações recebe 409. A posição e a reserva de Bruno não mudam |
| 4. Ordem de outro usuário | Cancelar e rastrear a ordem de Bruno recebem 404; a ordem continua `PENDENTE` e a auditoria registra `ACESSO_NEGADO` com o dono |
| 5. Isolamento | Ana só vê as próprias ordens, negociações e estado de recuperação, e não recebe pelo WebSocket a atualização da ordem de Bruno |
| Sem sessão ou CSRF | 401 sem login (inclusive no WebSocket) e 403 sem token CSRF |
| Força bruta | 5 senhas erradas seguidas causam 429 até para a senha correta; outros e-mails não são afetados; o acesso volta após o bloqueio |
| Id da sessão | O identificador devolvido não aparece no cookie, e o cookie é HttpOnly |

```bash
cd backend
./mvnw test -Dtest=SegurancaTest
```

## R15: componentes em contêineres

| Contêiner | Imagem | Papel | Porta no host |
| --- | --- | --- | --- |
| `stock-exchange-postgres` | `postgres:17` | Banco de dados, com volume `postgres_data` | `127.0.0.1:5433` |
| `backend` | `stock-exchange-backend`: build Maven em `eclipse-temurin:21-jdk`, execução em `eclipse-temurin:21-jre` | API REST, WebSocket, Matching Engine e agentes | `127.0.0.1:8080` |
| `frontend` | `stock-exchange-frontend`: build Vite em `node:22-alpine`, execução em `nginx-unprivileged` | Home Broker e proxy reverso para o backend | `127.0.0.1:8081` |

### Escolhas

- **Uma origem só.**
  - O Nginx serve o Home Broker e encaminha `/api`, `/ordens`, `/mercado` e `/ws` para o backend.
  - Assim, o navegador fala com um único endereço: o cookie `SameSite=Strict`, o CSRF e o WebSocket funcionam sem CORS.
  - `/ordens` e `/mercado` também são telas do front. O Nginx entrega a tela quando o navegador pede HTML e a API nos demais casos, como o proxy do Vite faz no desenvolvimento.
  - `/actuator` não é exposto pelo Nginx.
- **Ordem de subida com healthchecks.**
  - O backend só sobe depois que o banco está `healthy`.
  - O front só sobe depois de `/actuator/health` do backend responder `UP`.
- **Contêineres endurecidos:**
  - usuários sem root (backend 10001, Nginx 101);
  - sistema de arquivos somente leitura, só com `/tmp` gravável;
  - `cap_drop: ALL` e `no-new-privileges`;
  - limites de memória (backend 1 GB, front 128 MB), com a JVM usando até 75% do limite;
  - portas publicadas só em `127.0.0.1`.
- **Cabeçalhos no Nginx:**
  - `Content-Security-Policy`, que libera apenas o próprio site e a fonte Inter do Google Fonts;
  - `X-Frame-Options: DENY`, `X-Content-Type-Options`, `Referrer-Policy` e `Permissions-Policy`;
  - versão do servidor oculta;
  - corpo das requisições limitado a 64 KB.
- **Desligamento gracioso.** O backend termina as requisições em andamento (`server.shutdown: graceful`, 20 s). As conexões WebSocket ficam registradas como `REINICIO_SERVIDOR` (R11).
- **Segredos fora da imagem.**
  - A senha do banco vem do `.env` do backend, que está no `.dockerignore`.
  - Para HTTPS, basta `SESSION_COOKIE_SECURE=true`.

### Como subir

```bash
cd backend
docker compose --profile app up -d --build
```

Depois, acesse `http://localhost:8081`. Para desenvolver o front com recarga automática, continue usando `npm run dev` (porta 5173) com o backend do Docker.

### Teste de inicialização (06/12/2026)

Execução de `docker compose --profile app down` seguida de `up -d`, sem rebuild:

| Verificação | Resultado |
| --- | --- |
| Tempo até os 3 contêineres ficarem `healthy` | 29 s |
| Dados após recriar os contêineres | 52 ordens preservadas no volume |
| Home Broker em `http://localhost:8081` | 200; login, telas, ordens e WebSocket funcionando através do Nginx |
| Usuário de cada processo | backend `uid=10001`, front `uid=101 (nginx)` |
| Memória em uso | backend 346 MB / 1 GB, front 7 MB / 128 MB, banco 42 MB |
| Rotas | `/` e `/minhas-ordens` respondem HTML; `/api/auth/csrf` responde JSON; `/ordens` sem login responde 401; `/actuator/health` responde 404 pelo Nginx |
