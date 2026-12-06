package br.com.nataliasantos.distributedstockexchangesimulator;

import br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.ativo.Ativo;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.repository.ativo.AtivoRepository;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.mercado.MercadoAtualizado;
import br.com.nataliasantos.distributedstockexchangesimulator.utils.HttpTestUtil;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.net.http.WebSocket;
import java.net.http.WebSocketHandshakeException;
import java.util.Map;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.datasource.url=jdbc:h2:mem:mercado_ws;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa", "spring.datasource.password="
})
class MercadoWebSocketTest {
    private static final String CAMINHO = "/ws/mercado";
    @LocalServerPort int port;
    @Autowired AtivoRepository ativos;
    @Autowired JdbcTemplate jdbc;
    @Autowired ApplicationEventPublisher eventos;
    @Autowired TransactionTemplate transacao;

    @Test
    void recusaConexaoSemLogin() {
        try (var cliente = new HttpTestUtil(port)) {
            var erro = assertThrows(ExecutionException.class,
                    () -> cliente.conectarWebSocket(CAMINHO, new Mensagens()));
            var handshake = assertInstanceOf(WebSocketHandshakeException.class, erro.getCause());
            assertEquals(401, handshake.getResponse().statusCode());
        }
    }

    @Test
    void notificaDoisClientesAoAbrirNegociarECancelarOferta() throws Exception {
        try (var vendedor = new HttpTestUtil(port); var comprador = new HttpTestUtil(port)) {
            long vendedorId = entrar(vendedor, "vendedor@example.test");
            long compradorId = entrar(comprador, "comprador@example.test");
            long ativo = ativos.save(new Ativo("WS1", "Ativo de teste", new BigDecimal("19.00"), 10)).getId();
            jdbc.update("insert into posicao (usuario_id, ativo_id, quantidade) values (?, ?, 10)", vendedorId, ativo);
            jdbc.update("update usuario set saldo_caixa = 100 where id = ?", compradorId);

            var mensagensVendedor = new Mensagens();
            var mensagensComprador = new Mensagens();
            var socketVendedor = vendedor.conectarWebSocket(CAMINHO, mensagensVendedor);
            var socketComprador = comprador.conectarWebSocket(CAMINHO, mensagensComprador);
            try {
                var venda = enviar(vendedor, "POST", "/ordens", ordem(ativo, "VENDA", 5, 20));
                assertEquals(201, venda.statusCode(), venda.body());
                long vendaId = vendedor.dados(venda).get("id").asLong();
                mensagensVendedor.conferir(ativo);
                mensagensComprador.conferir(ativo);
                var livro = comprador.enviar("GET", "/api/ativos/" + ativo + "/livro-ofertas", null, null);
                assertEquals(5, comprador.dados(livro).get("vendas").get(0).get("quantidadeRestante").asInt());

                var compra = enviar(comprador, "POST", "/ordens", ordem(ativo, "COMPRA", 3, 21));
                assertEquals(201, compra.statusCode(), compra.body());
                assertEquals("EXECUTADA", comprador.dados(compra).get("status").asString());
                mensagensVendedor.conferir(ativo);
                mensagensComprador.conferir(ativo);
                livro = comprador.enviar("GET", "/api/ativos/" + ativo + "/livro-ofertas", null, null);
                assertEquals(2, comprador.dados(livro).get("vendas").get(0).get("quantidadeRestante").asInt());
                assertEquals(new BigDecimal("20.00"), ativos.findById(ativo).orElseThrow().getPrecoAtual());

                assertEquals(200, enviar(vendedor, "DELETE", "/ordens/" + vendaId, null).statusCode());
                mensagensVendedor.conferir(ativo);
                mensagensComprador.conferir(ativo);
                assertEquals(200, enviar(vendedor, "DELETE", "/ordens/" + vendaId, null).statusCode());
                transacao.executeWithoutResult(status -> {
                    eventos.publishEvent(new MercadoAtualizado(ativo));
                    status.setRollbackOnly();
                });
                mensagensVendedor.semEventoDeMercado();
                mensagensComprador.semEventoDeMercado();
            } finally {
                socketVendedor.abort();
                socketComprador.abort();
            }
        }
    }

    private long entrar(HttpTestUtil cliente, String email) throws Exception {
        var cadastro = enviar(cliente, "POST", "/api/auth/cadastro",
                Map.of("nome", "Investidor teste", "email", email, "senha", "Senha123!"));
        assertEquals(201, cadastro.statusCode(), cadastro.body());
        var login = enviar(cliente, "POST", "/api/auth/login", Map.of("email", email, "senha", "Senha123!"));
        assertEquals(200, login.statusCode(), login.body());
        return cliente.dados(cadastro).get("id").asLong();
    }

    private java.net.http.HttpResponse<String> enviar(HttpTestUtil cliente, String metodo, String rota, Object corpo)
            throws Exception {
        var csrf = cliente.enviar("GET", "/api/auth/csrf", null, null);
        assertEquals(200, csrf.statusCode());
        return cliente.enviar(metodo, rota, corpo, cliente.dados(csrf));
    }

    private Map<String, Object> ordem(long ativo, String tipo, int quantidade, int preco) {
        return Map.of("ativo", ativo, "tipo", tipo, "quantidade", quantidade, "preco", preco);
    }

    private static class Mensagens implements WebSocket.Listener {
        private final LinkedBlockingQueue<String> fila = new LinkedBlockingQueue<>();
        private final StringBuilder texto = new StringBuilder();

        @Override
        public CompletionStage<?> onText(WebSocket websocket, CharSequence parte, boolean ultima) {
            texto.append(parte);
            if (ultima) {
                fila.add(texto.toString());
                texto.setLength(0);
            }
            websocket.request(1);
            return null;
        }

        void conferir(long ativo) throws InterruptedException {
            var evento = proximoEventoDeMercado(5_000);
            assertNotNull(evento, "O cliente não recebeu a notificação");
            assertEquals(ativo, evento.get("ativoId").asLong());
        }

        void semEventoDeMercado() throws InterruptedException {
            assertNull(proximoEventoDeMercado(500));
        }

        private JsonNode proximoEventoDeMercado(long milissegundos) throws InterruptedException {
            long limite = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(milissegundos);
            while (true) {
                var textoRecebido = fila.poll(limite - System.nanoTime(), TimeUnit.NANOSECONDS);
                if (textoRecebido == null) {
                    return null;
                }
                var evento = new JsonMapper().readTree(textoRecebido);
                if ("MERCADO_ATUALIZADO".equals(evento.get("tipo").asString())) {
                    return evento;
                }
            }
        }
    }
}
