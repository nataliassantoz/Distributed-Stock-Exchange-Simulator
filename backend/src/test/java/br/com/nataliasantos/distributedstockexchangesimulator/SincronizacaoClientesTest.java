package br.com.nataliasantos.distributedstockexchangesimulator;

import br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.ativo.Ativo;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.repository.ativo.AtivoRepository;
import br.com.nataliasantos.distributedstockexchangesimulator.utils.HttpTestUtil;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.datasource.url=jdbc:h2:mem:sincronizacao_clientes;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa", "spring.datasource.password="
})
class SincronizacaoClientesTest {
    private static final String CAMINHO = "/ws/mercado";
    @LocalServerPort int port;
    @Autowired AtivoRepository ativos;
    @Autowired JdbcTemplate jdbc;

    @Test
    void tresClientesRecebemOMesmoEstadoENotificacoesPrivadas() throws Exception {
        try (var vendedor = new HttpTestUtil(port); var comprador = new HttpTestUtil(port);
             var observador = new HttpTestUtil(port)) {
            long vendedorId = entrar(vendedor, "sync.vendedor@example.test");
            long compradorId = entrar(comprador, "sync.comprador@example.test");
            entrar(observador, "sync.observador@example.test");
            long ativo = ativos.save(new Ativo("SNC3", "Ativo sincronizado", new BigDecimal("19.00"), 10)).getId();
            jdbc.update("insert into posicao (usuario_id, ativo_id, quantidade) values (?, ?, 10)", vendedorId, ativo);
            jdbc.update("update usuario set saldo_caixa = 100 where id = ?", compradorId);

            var eventosVendedor = new Eventos();
            var eventosComprador = new Eventos();
            var eventosObservador = new Eventos();
            var socketVendedor = vendedor.conectarWebSocket(CAMINHO, eventosVendedor);
            var socketComprador = comprador.conectarWebSocket(CAMINHO, eventosComprador);
            var socketObservador = observador.conectarWebSocket(CAMINHO, eventosObservador);
            var todos = List.of(eventosVendedor, eventosComprador, eventosObservador);
            try {
                assertEquals(3, eventosObservador.aguardarConectados(3).get("quantidade").asLong());

                var venda = enviar(vendedor, "POST", "/ordens", ordem(ativo, "VENDA", 5, 20));
                assertEquals(201, venda.statusCode(), venda.body());
                long vendaId = vendedor.dados(venda).get("id").asLong();
                long sequenciaInclusao = -1;
                for (var eventos : todos) {
                    var mercado = eventos.proximo("MERCADO_ATUALIZADO");
                    assertEquals(ativo, mercado.get("ativoId").asLong());
                    assertEquals("SNC3", mercado.get("codigoAtivo").asString());
                    if (sequenciaInclusao < 0) sequenciaInclusao = mercado.get("sequencia").asLong();
                    assertEquals(sequenciaInclusao, mercado.get("sequencia").asLong());
                }
                var vendaPendente = eventosVendedor.proximo("ORDEM_ATUALIZADA");
                assertEquals(vendaId, vendaPendente.get("ordemId").asLong());
                assertEquals("PENDENTE", vendaPendente.get("status").asString());
                assertEquals(0, vendaPendente.get("quantidadeExecutadaAgora").asInt());

                var compra = enviar(comprador, "POST", "/ordens", ordem(ativo, "COMPRA", 3, 21));
                assertEquals(201, compra.statusCode(), compra.body());
                long compraId = comprador.dados(compra).get("id").asLong();
                for (var eventos : todos) {
                    var mercado = eventos.proximo("MERCADO_ATUALIZADO");
                    assertEquals(0, new BigDecimal("20.00").compareTo(mercado.get("precoAtual").decimalValue()));
                    assertEquals(sequenciaInclusao + 1, mercado.get("sequencia").asLong());
                }
                var vendaParcial = eventosVendedor.proximo("ORDEM_ATUALIZADA");
                assertEquals(vendaId, vendaParcial.get("ordemId").asLong());
                assertEquals("PENDENTE", vendaParcial.get("status").asString());
                assertEquals(3, vendaParcial.get("quantidadeExecutadaAgora").asInt());
                assertEquals(2, vendaParcial.get("quantidadeRestante").asInt());
                var compraExecutada = eventosComprador.proximo("ORDEM_ATUALIZADA");
                assertEquals(compraId, compraExecutada.get("ordemId").asLong());
                assertEquals("EXECUTADA", compraExecutada.get("status").asString());
                assertEquals(3, compraExecutada.get("quantidadeExecutadaAgora").asInt());
                assertEquals(0, new BigDecimal("20.00").compareTo(compraExecutada.get("precoExecucao").decimalValue()));
                assertNull(eventosObservador.proximo("ORDEM_ATUALIZADA", 500));
                assertNull(eventosComprador.proximo("ORDEM_ATUALIZADA", 300));

                for (var cliente : List.of(vendedor, comprador, observador)) {
                    var livro = cliente.dados(cliente.enviar("GET", "/api/ativos/" + ativo + "/livro-ofertas", null, null));
                    assertEquals(1, livro.get("vendas").size());
                    assertEquals(2, livro.get("vendas").get(0).get("quantidadeRestante").asInt());
                    assertEquals(0, livro.get("compras").size());
                    var negocios = cliente.dados(cliente.enviar("GET", "/api/ativos/" + ativo + "/negociacoes", null, null));
                    assertEquals(1, negocios.size());
                    assertEquals(3, negocios.get(0).get("quantidade").asInt());
                }

                assertEquals(200, enviar(vendedor, "DELETE", "/ordens/" + vendaId, null).statusCode());
                for (var eventos : todos) {
                    assertEquals(sequenciaInclusao + 2, eventos.proximo("MERCADO_ATUALIZADO").get("sequencia").asLong());
                }
                var vendaCancelada = eventosVendedor.proximo("ORDEM_ATUALIZADA");
                assertEquals("CANCELADA", vendaCancelada.get("status").asString());

                socketObservador.sendClose(WebSocket.NORMAL_CLOSURE, "").get(5, TimeUnit.SECONDS);
                assertEquals(2, eventosVendedor.aguardarConectados(2).get("quantidade").asLong());
                assertEquals(2, eventosComprador.aguardarConectados(2).get("quantidade").asLong());
            } finally {
                socketVendedor.abort();
                socketComprador.abort();
                socketObservador.abort();
            }
        }
    }

    @Test
    void mesmoInvestidorEmDuasAbasContaComoUmConectadoERecebeEmAmbas() throws Exception {
        try (var aba1 = new HttpTestUtil(port); var aba2 = new HttpTestUtil(port);
             var contraparte = new HttpTestUtil(port)) {
            long investidorId = entrar(aba1, "sync.abas@example.test");
            login(aba2, "sync.abas@example.test");
            long contraparteId = entrar(contraparte, "sync.contraparte@example.test");
            long ativo = ativos.save(new Ativo("SNC4", "Ativo em duas abas", new BigDecimal("10.00"), 10)).getId();
            jdbc.update("update usuario set saldo_caixa = 100 where id = ?", investidorId);
            jdbc.update("insert into posicao (usuario_id, ativo_id, quantidade) values (?, ?, 10)", contraparteId, ativo);

            var eventosAba1 = new Eventos();
            var eventosAba2 = new Eventos();
            var eventosContraparte = new Eventos();
            var socket1 = aba1.conectarWebSocket(CAMINHO, eventosAba1);
            var socket2 = aba2.conectarWebSocket(CAMINHO, eventosAba2);
            var socket3 = contraparte.conectarWebSocket(CAMINHO, eventosContraparte);
            try {
                assertEquals(2, eventosContraparte.aguardarConectados(2).get("quantidade").asLong());

                var compra = enviar(aba1, "POST", "/ordens", ordem(ativo, "COMPRA", 2, 10));
                assertEquals(201, compra.statusCode(), compra.body());
                long compraId = aba1.dados(compra).get("id").asLong();
                assertEquals(compraId, eventosAba1.proximo("ORDEM_ATUALIZADA").get("ordemId").asLong());
                assertEquals(compraId, eventosAba2.proximo("ORDEM_ATUALIZADA").get("ordemId").asLong());
                assertNull(eventosContraparte.proximo("ORDEM_ATUALIZADA", 500));
            } finally {
                socket1.abort();
                socket2.abort();
                socket3.abort();
            }
        }
    }

    private long entrar(HttpTestUtil cliente, String email) throws Exception {
        var cadastro = enviar(cliente, "POST", "/api/auth/cadastro",
                Map.of("nome", "Investidor teste", "email", email, "senha", "Senha123!"));
        assertEquals(201, cadastro.statusCode(), cadastro.body());
        login(cliente, email);
        return cliente.dados(cadastro).get("id").asLong();
    }

    private void login(HttpTestUtil cliente, String email) throws Exception {
        var login = enviar(cliente, "POST", "/api/auth/login", Map.of("email", email, "senha", "Senha123!"));
        assertEquals(200, login.statusCode(), login.body());
    }

    private HttpResponse<String> enviar(HttpTestUtil cliente, String metodo, String rota, Object corpo) throws Exception {
        var csrf = cliente.enviar("GET", "/api/auth/csrf", null, null);
        assertEquals(200, csrf.statusCode());
        return cliente.enviar(metodo, rota, corpo, cliente.dados(csrf));
    }

    private Map<String, Object> ordem(long ativo, String tipo, int quantidade, int preco) {
        return Map.of("ativo", ativo, "tipo", tipo, "quantidade", quantidade, "preco", preco);
    }

    private static class Eventos implements WebSocket.Listener {
        private final JsonMapper json = new JsonMapper();
        private final LinkedBlockingQueue<JsonNode> fila = new LinkedBlockingQueue<>();
        private final List<JsonNode> ignorados = new java.util.concurrent.CopyOnWriteArrayList<>();
        private final StringBuilder texto = new StringBuilder();

        @Override
        public CompletionStage<?> onText(WebSocket websocket, CharSequence parte, boolean ultima) {
            texto.append(parte);
            if (ultima) {
                fila.add(json.readTree(texto.toString()));
                texto.setLength(0);
            }
            websocket.request(1);
            return null;
        }

        JsonNode proximo(String tipo) throws InterruptedException {
            var evento = proximo(tipo, 5_000);
            assertNotNull(evento, "O cliente não recebeu " + tipo);
            return evento;
        }

        JsonNode proximo(String tipo, long milissegundos) throws InterruptedException {
            for (var evento : ignorados) {
                if (tipo.equals(evento.get("tipo").asString())) {
                    ignorados.remove(evento);
                    return evento;
                }
            }
            long limite = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(milissegundos);
            while (true) {
                var evento = fila.poll(limite - System.nanoTime(), TimeUnit.NANOSECONDS);
                if (evento == null) {
                    return null;
                }
                if (tipo.equals(evento.get("tipo").asString())) {
                    return evento;
                }
                ignorados.add(evento);
            }
        }

        JsonNode aguardarConectados(long quantidade) throws InterruptedException {
            long limite = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (System.nanoTime() < limite) {
                var evento = proximo("INVESTIDORES_CONECTADOS", 500);
                if (evento != null && evento.get("quantidade").asLong() == quantidade) {
                    return evento;
                }
            }
            fail("Quantidade de investidores conectados diferente de " + quantidade);
            return null;
        }
    }
}
