# Notificações de mercado em tempo real (RT-001)

1. Suba o backend, abra `backend/bruno` no Bruno Desktop e selecione **Local**.
   Se mudar a porta, ajuste `baseUrl` e `wsBaseUrl` para o mesmo servidor.
2. Execute **autenticacao → Login**. Confira HTTP 200. Essa requisição guarda
   o `idSessao` em uma variável de execução usada para montar o cookie
   `JSESSIONID` no handshake. Se a sessão expirar, faça login e conecte novamente.
3. Abra **tempo-real → Acompanhar mercado A** e clique em **Connect**.
   Repita em **Acompanhar mercado B**, mantendo a primeira aba conectada.
   São duas conexões independentes que usam a mesma sessão autenticada.
   O servidor envia as mensagens assim que o mercado muda.
4. Em outra aba, use **ordens → Registrar compra** ou **Registrar venda** com
   um ativo existente (`ordemAtivoId`) e recursos suficientes. Confira HTTP 201.
   Cada conexão deve receber uma mensagem como esta, com o ID do ativo usado:

   ```json
   {"tipo":"MERCADO_ATUALIZADO","ativoId":123}
   ```

5. Use **ordens → Consultar livro de ofertas** para comparar as filas antes e
   depois. Se a ordem ficou pendente, ela deve aparecer no livro. Se uma ordem
   compatível de outro investidor for executada, confira a quantidade restante
   no livro e o preço em **ativos → buscarAtivos**.
6. Cancele uma ordem pendente com o investidor que a registrou. Confira HTTP
   200 e um aviso em cada conexão. Ao repetir o cancelamento, confira que
   continua retornando HTTP 200 e que nenhuma nova mensagem chega.

Para testar com investidores distintos, mantenha as conexões de observação
abertas e envie a ordem compatível com outro cliente autenticado. Para verificar
a recusa do handshake, faça um teste com o cabeçalho `Cookie` desabilitado e
sem uma sessão autenticada. O esperado é HTTP 401.

Consulte o [guia de ordens](../ordens/README.md) para preparar saldo e posições.
