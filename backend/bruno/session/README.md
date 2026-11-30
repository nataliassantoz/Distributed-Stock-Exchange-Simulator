# Sessões ativas — SESSION-001

Abra `backend/bruno` e selecione o ambiente **Local**. Inicie a API, faça login
na pasta **autenticacao** e mantenha os cookies habilitados.

Execute **Consultar sessao atual**, **Listar sessoes** e **Logout**.
O logout obtém automaticamente o CSRF com o cookie da sessão.
**Obter CSRF para logout** pode ser executada separadamente para diagnóstico.
Após o logout, **Consultar apos logout** e **Listar apos logout** devem
retornar HTTP 401.

Para validar duas sessões, use dois clientes com cookies separados. Faça login
em ambos e encerre a sessão somente no primeiro. No segundo, repita
**Consultar sessao atual** e **Listar sessoes**. Ambas devem retornar HTTP 200.
