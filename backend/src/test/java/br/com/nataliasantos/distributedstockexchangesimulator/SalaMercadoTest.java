package br.com.nataliasantos.distributedstockexchangesimulator;

import br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.ativo.Ativo;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.repository.ativo.AtivoRepository;
import br.com.nataliasantos.distributedstockexchangesimulator.utils.HttpTestUtil;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.util.Map;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.datasource.url=jdbc:h2:mem:sala_mercado;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa", "spring.datasource.password="
})
class SalaMercadoTest {
    private static final String CAMINHO = "/ws/mercado";
    @LocalServerPort int port;
    @Autowired AtivoRepository ativos;

    @Test
    void investidoresEntramESaemDaSalaEOsDemaisSaoAvisados() throws Exception {
        try (var ana = new HttpTestUtil(port); var bruno = new HttpTestUtil(port)) {
            long anaId = entrar(ana, "Ana Sala", "ana.sala@example.test");
            long brunoId = entrar(bruno, "Bruno Sala", "bruno.sala@example.test");
            assertFalse(sala(ana).get("presente").asBoolean());

            var mensagensAna = new Mensagens();
            var socketAna = ana.conectarWebSocket(CAMINHO, mensagensAna);
            mensagensAna.esperar("SALA_MERCADO", evento -> evento.get("investidorId").asLong() == anaId);

            var mensagensBruno = new Mensagens();
            var abaBruno = bruno.conectarWebSocket(CAMINHO, mensagensBruno);
            var entrada = mensagensAna.esperar("SALA_MERCADO", evento -> evento.get("investidorId").asLong() == brunoId);
            assertEquals("ENTRADA", entrada.get("evento").asString());
            assertEquals("Bruno Sala", entrada.get("nome").asString());
            assertEquals(2, entrada.get("presentes").asLong());

            var presenca = sala(ana);
            assertTrue(presenca.get("presente").asBoolean());
            assertEquals(2, presenca.get("quantidade").asLong());
            assertEquals("Ana Sala", presenca.get("participantes").get(0).get("nome").asString());

            var segundaAba = bruno.conectarWebSocket(CAMINHO, new Mensagens());
            segundaAba.sendClose(WebSocket.NORMAL_CLOSURE, "").get(5, TimeUnit.SECONDS);
            mensagensAna.semMensagem("SALA_MERCADO", 700);
            assertEquals(2, sala(ana).get("quantidade").asLong());

            abaBruno.sendClose(WebSocket.NORMAL_CLOSURE, "").get(5, TimeUnit.SECONDS);
            var saida = mensagensAna.esperar("SALA_MERCADO", evento -> evento.get("investidorId").asLong() == brunoId);
            assertEquals("SAIDA", saida.get("evento").asString());
            assertEquals("ENCERRADA_PELO_CLIENTE", saida.get("motivo").asString());
            assertEquals(1, saida.get("presentes").asLong());

            var depois = sala(bruno);
            assertFalse(depois.get("presente").asBoolean());
            assertEquals(1, depois.get("quantidade").asLong());
            socketAna.abort();
        }
    }

    @Test
    void ordemRecusadaChegaEmTempoRealSoParaQuemEnviou() throws Exception {
        try (var ana = new HttpTestUtil(port); var bruno = new HttpTestUtil(port)) {
            entrar(ana, "Ana Recusa", "ana.recusa@example.test");
            entrar(bruno, "Bruno Recusa", "bruno.recusa@example.test");
            long ativo = ativos.save(new Ativo("REC1", "Ativo de recusa", new BigDecimal("20.00"), 100)).getId();

            var mensagensAna = new Mensagens();
            var mensagensBruno = new Mensagens();
            var outraAbaBruno = new Mensagens();
            var socketAna = ana.conectarWebSocket(CAMINHO, mensagensAna);
            var socketBruno = bruno.conectarWebSocket(CAMINHO, mensagensBruno);
            var segundaAba = bruno.conectarWebSocket(CAMINHO, outraAbaBruno);
            try {
                var compra = enviar(bruno, "POST", "/ordens",
                        Map.of("ativo", ativo, "tipo", "COMPRA", "quantidade", 5, "preco", 20));
                assertEquals(409, compra.statusCode(), compra.body());

                for (var mensagens : new Mensagens[]{mensagensBruno, outraAbaBruno}) {
                    var recusa = mensagens.esperar("ORDEM_RECUSADA", evento -> true);
                    assertEquals(ativo, recusa.get("ativoId").asLong());
                    assertEquals("COMPRA", recusa.get("lado").asString());
                    assertEquals(5, recusa.get("quantidade").asInt());
                    assertEquals(409, recusa.get("status").asInt());
                    assertEquals("Saldo disponível insuficiente para a compra", recusa.get("motivo").asString());
                    assertTrue(recusa.get("rastreio").asString().startsWith("ORD-"));
                }
                mensagensAna.semMensagem("ORDEM_RECUSADA", 700);

                var venda = enviar(bruno, "POST", "/ordens",
                        Map.of("ativo", ativo, "tipo", "VENDA", "quantidade", 1, "preco", 20));
                assertEquals(409, venda.statusCode(), venda.body());
                assertEquals("Quantidade disponível insuficiente para a venda",
                        mensagensBruno.esperar("ORDEM_RECUSADA", evento -> "VENDA".equals(evento.get("lado").asString()))
                                .get("motivo").asString());
            } finally {
                socketAna.abort();
                socketBruno.abort();
                segundaAba.abort();
            }
        }
    }

    private JsonNode sala(HttpTestUtil cliente) throws Exception {
        var resposta = cliente.enviar("GET", "/api/sala", null, null);
        assertEquals(200, resposta.statusCode(), resposta.body());
        return cliente.dados(resposta);
    }

    private long entrar(HttpTestUtil cliente, String nome, String email) throws Exception {
        var cadastro = enviar(cliente, "POST", "/api/auth/cadastro",
                Map.of("nome", nome, "email", email, "senha", "Senha123!"));
        assertEquals(201, cadastro.statusCode(), cadastro.body());
        var login = enviar(cliente, "POST", "/api/auth/login", Map.of("email", email, "senha", "Senha123!"));
        assertEquals(200, login.statusCode(), login.body());
        return cliente.dados(cadastro).get("id").asLong();
    }

    private HttpResponse<String> enviar(HttpTestUtil cliente, String metodo, String rota, Object corpo) throws Exception {
        var csrf = cliente.enviar("GET", "/api/auth/csrf", null, null);
        assertEquals(200, csrf.statusCode());
        return cliente.enviar(metodo, rota, corpo, cliente.dados(csrf));
    }

    private static class Mensagens implements WebSocket.Listener {
        private static final JsonMapper JSON = new JsonMapper();
        private final LinkedBlockingQueue<JsonNode> fila = new LinkedBlockingQueue<>();
        private final StringBuilder texto = new StringBuilder();

        @Override
        public CompletionStage<?> onText(WebSocket websocket, CharSequence parte, boolean ultima) {
            texto.append(parte);
            if (ultima) {
                fila.add(JSON.readTree(texto.toString()));
                texto.setLength(0);
            }
            websocket.request(1);
            return null;
        }

        JsonNode esperar(String tipo, Predicate<JsonNode> condicao) throws InterruptedException {
            long limite = System.currentTimeMillis() + 5_000;
            while (System.currentTimeMillis() < limite) {
                var evento = fila.poll(limite - System.currentTimeMillis(), TimeUnit.MILLISECONDS);
                if (evento != null && tipo.equals(evento.get("tipo").asString()) && condicao.test(evento)) {
                    return evento;
                }
            }
            return fail("Mensagem " + tipo + " não recebida");
        }

        void semMensagem(String tipo, long espera) throws InterruptedException {
            long limite = System.currentTimeMillis() + espera;
            while (System.currentTimeMillis() < limite) {
                var evento = fila.poll(limite - System.currentTimeMillis(), TimeUnit.MILLISECONDS);
                if (evento != null && tipo.equals(evento.get("tipo").asString())) {
                    fail("Mensagem " + tipo + " inesperada: " + evento);
                }
            }
        }
    }
}
