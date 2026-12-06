package br.com.nataliasantos.distributedstockexchangesimulator;

import br.com.nataliasantos.distributedstockexchangesimulator.core.enums.MotivoDesconexao;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.ativo.Ativo;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.repository.ativo.AtivoRepository;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.conexoes.ConexoesService;
import br.com.nataliasantos.distributedstockexchangesimulator.utils.HttpTestUtil;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.datasource.url=jdbc:h2:mem:recuperacao_falhas;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa", "spring.datasource.password=",
        "mercado.tempo-real.heartbeat.intervalo=200ms", "mercado.tempo-real.heartbeat.tolerancia=1s"
})
class RecuperacaoFalhasTest {
    @LocalServerPort int port;
    @Autowired AtivoRepository ativos;
    @Autowired JdbcTemplate jdbc;
    @Autowired ConexoesService conexoes;

    @Test
    void detectaEncerramentoNormalQuedaDeRedeEClienteSemResposta() throws Exception {
        try (var cliente = new HttpTestUtil(port)) {
            long investidor = entrar(cliente);

            var normal = cliente.conectarWebSocket("/ws/mercado", new WebSocket.Listener() {});
            aguardar(() -> conexoesAtivas(investidor) == 1);
            var historico = cliente.dados(cliente.enviar("GET", "/api/conexoes", null, null));
            assertTrue(historico.get(0).get("ativa").asBoolean());
            assertTrue(historico.get(0).get("sessaoAtual").asBoolean());
            normal.sendClose(WebSocket.NORMAL_CLOSURE, "saindo").get(5, TimeUnit.SECONDS);
            aguardar(() -> conexoesAtivas(investidor) == 0);
            assertEquals("ENCERRADA_PELO_CLIENTE", ultimoMotivo(investidor));

            var queda = cliente.conectarWebSocket("/ws/mercado", new WebSocket.Listener() {});
            aguardar(() -> conexoesAtivas(investidor) == 1);
            queda.abort();
            aguardar(() -> conexoesAtivas(investidor) == 0);
            assertEquals("QUEDA_DE_REDE", ultimoMotivo(investidor));

            cliente.conectarWebSocket("/ws/mercado", new WebSocket.Listener() {
                @Override
                public void onOpen(WebSocket websocket) {
                }
            });
            aguardar(() -> conexoesAtivas(investidor) == 1);
            aguardar(() -> conexoesAtivas(investidor) == 0);
            assertEquals("SEM_RESPOSTA", ultimoMotivo(investidor));
            assertEquals(4000, jdbc.queryForObject("""
                    select codigo_fechamento from conexao_cliente where usuario_id = ? order by id desc limit 1
                    """, Integer.class, investidor));

            var respondendo = cliente.conectarWebSocket("/ws/mercado", new WebSocket.Listener() {});
            aguardar(() -> conexoesAtivas(investidor) == 1);
            Thread.sleep(1_500);
            assertEquals(1, conexoesAtivas(investidor), "Cliente que responde ao heartbeat não pode ser derrubado");
            respondendo.abort();

            var lista = cliente.dados(cliente.enviar("GET", "/api/conexoes", null, null));
            assertEquals(4, lista.size());
            assertEquals("SEM_RESPOSTA", lista.get(1).get("motivo").asString());
            assertFalse(lista.get(1).get("descricaoMotivo").asString().isBlank());
        }
    }

    @Test
    void investidorReconectaERecuperaOEstadoAlteradoDuranteADesconexao() throws Exception {
        var ativo = ativos.save(new Ativo("RCP3", "Ativo de recuperação", new BigDecimal("100.00"), 1000));
        try (var joao = new HttpTestUtil(port); var vendedor = new HttpTestUtil(port)) {
            long idJoao = entrar(joao);
            long idVendedor = entrar(vendedor);
            jdbc.update("update usuario set saldo_caixa = 2000.00 where id = ?", idJoao);
            jdbc.update("insert into posicao (usuario_id, ativo_id, quantidade) values (?, ?, 50)", idVendedor, ativo.getId());

            var compra = enviar(joao, "POST", "/ordens", pedido(ativo.getId(), "COMPRA", 10, "100.00"));
            assertEquals(201, compra.statusCode(), compra.body());
            long ordem = joao.dados(compra).get("id").asLong();

            var socket = joao.conectarWebSocket("/ws/mercado", new WebSocket.Listener() {});
            aguardar(() -> conexoesAtivas(idJoao) == 1);
            socket.abort();
            aguardar(() -> conexoesAtivas(idJoao) == 0);

            assertEquals(201, enviar(vendedor, "POST", "/ordens", pedido(ativo.getId(), "VENDA", 4, "100.00")).statusCode());

            var mensagens = new ArrayList<String>();
            var reconexao = joao.conectarWebSocket("/ws/mercado", new WebSocket.Listener() {
                @Override
                public CompletionStage<?> onText(WebSocket websocket, CharSequence texto, boolean ultima) {
                    mensagens.add(texto.toString());
                    websocket.request(1);
                    return null;
                }
            });
            aguardar(() -> conexoesAtivas(idJoao) == 1);

            var estado = joao.dados(joao.enviar("GET", "/api/conexoes/recuperacao", null, null));
            assertEquals(idJoao, estado.get("investidor").asLong());
            assertPreco("1600.00", estado.get("saldo").get("saldoCaixa"));
            assertPreco("600.00", estado.get("saldo").get("saldoReservado"));
            assertPreco("1000.00", estado.get("saldo").get("saldoDisponivel"));
            assertEquals(1, estado.get("carteira").size());
            assertEquals(4, estado.get("carteira").get(0).get("quantidade").asInt());
            assertEquals(1, estado.get("ordensPendentes").size());
            assertEquals(ordem, estado.get("ordensPendentes").get(0).get("id").asLong());
            assertEquals(6, estado.get("ordensPendentes").get(0).get("quantidadeRestante").asInt());
            assertEquals("QUEDA_DE_REDE", estado.get("ultimaDesconexao").get("motivo").asString());
            assertEquals(1, estado.get("negociacoesDesdeDesconexao").size());
            assertEquals(4, estado.get("negociacoesDesdeDesconexao").get(0).get("quantidade").asInt());
            assertEquals("COMPRA", estado.get("negociacoesDesdeDesconexao").get(0).get("lado").asString());

            assertEquals(201, enviar(vendedor, "POST", "/ordens", pedido(ativo.getId(), "VENDA", 6, "100.00")).statusCode());
            aguardar(() -> mensagens.stream().anyMatch(m -> m.contains("ORDEM_ATUALIZADA") && m.contains("EXECUTADA")));
            reconexao.abort();

            try (var anonimo = new HttpTestUtil(port)) {
                assertEquals(401, anonimo.enviar("GET", "/api/conexoes/recuperacao", null, null).statusCode());
            }
        }
    }

    @Test
    void reenvioComAMesmaChaveNaoDuplicaAOrdem() throws Exception {
        var ativo = ativos.save(new Ativo("IDP3", "Ativo idempotente", new BigDecimal("10.00"), 1000));
        try (var cliente = new HttpTestUtil(port); var executor = Executors.newFixedThreadPool(5)) {
            long investidor = entrar(cliente);
            jdbc.update("update usuario set saldo_caixa = 1000.00 where id = ?", investidor);
            var chave = Map.of("Idempotency-Key", UUID.randomUUID().toString());
            var pedido = pedido(ativo.getId(), "COMPRA", 5, "10.00");

            var primeiro = enviar(cliente, "POST", "/ordens", pedido, chave);
            assertEquals(201, primeiro.statusCode(), primeiro.body());
            var repetido = enviar(cliente, "POST", "/ordens", pedido, chave);
            assertEquals(200, repetido.statusCode(), repetido.body());
            assertEquals(cliente.dados(primeiro).get("id").asLong(), cliente.dados(repetido).get("id").asLong());
            assertEquals(409, enviar(cliente, "POST", "/ordens", pedido(ativo.getId(), "COMPRA", 6, "10.00"), chave).statusCode());
            assertEquals(400, enviar(cliente, "POST", "/ordens", pedido, Map.of("Idempotency-Key", "x")).statusCode());

            var concorrente = Map.of("Idempotency-Key", UUID.randomUUID().toString());
            var token = csrf(cliente);
            var largada = new CountDownLatch(5);
            Callable<Integer> tentativa = () -> {
                largada.countDown();
                largada.await(5, TimeUnit.SECONDS);
                return cliente.enviar("POST", "/ordens", pedido, token, concorrente).statusCode();
            };
            var futuros = new ArrayList<java.util.concurrent.Future<Integer>>();
            for (int i = 0; i < 5; i++) futuros.add(executor.submit(tentativa));
            var status = new ArrayList<Integer>();
            for (var futuro : futuros) status.add(futuro.get(15, TimeUnit.SECONDS));
            assertEquals(1, status.stream().filter(s -> s == 201).count(), status.toString());
            assertEquals(4, status.stream().filter(s -> s == 200).count(), status.toString());

            assertEquals(2, jdbc.queryForObject("select count(*) from ordem where usuario_id = ?", Integer.class, investidor));
            assertPreco("100.00", jdbc.queryForObject("select saldo_reservado from usuario where id = ?", BigDecimal.class, investidor));
        }
    }

    @Test
    void conexoesQueFicaramAbertasAntesDoReinicioSaoEncerradas() throws Exception {
        try (var cliente = new HttpTestUtil(port)) {
            long investidor = entrar(cliente);
            jdbc.update("""
                    insert into conexao_cliente (usuario_id, sessao_id, conexao_id, conectada_em)
                    values (?, 'antiga', ?, ?)
                    """, investidor, UUID.randomUUID().toString(), Timestamp.from(Instant.now().minus(1, ChronoUnit.HOURS)));
            assertEquals(1, conexoes.encerrarAbertas(MotivoDesconexao.REINICIO_SERVIDOR));
            assertEquals("REINICIO_SERVIDOR", ultimoMotivo(investidor));
        }
    }

    private int conexoesAtivas(long investidor) {
        return jdbc.queryForObject("select count(*) from conexao_cliente where usuario_id = ? and desconectada_em is null",
                Integer.class, investidor);
    }

    private String ultimoMotivo(long investidor) {
        return jdbc.queryForObject("""
                select motivo from conexao_cliente where usuario_id = ? and desconectada_em is not null
                order by desconectada_em desc, id desc limit 1
                """, String.class, investidor);
    }

    private void aguardar(BooleanSupplier condicao) throws InterruptedException {
        long limite = System.currentTimeMillis() + 5_000;
        while (!condicao.getAsBoolean()) {
            if (System.currentTimeMillis() > limite) fail("Condição não atingida em 5 s");
            Thread.sleep(50);
        }
    }

    private void assertPreco(String esperado, JsonNode valor) {
        assertPreco(esperado, valor.decimalValue());
    }

    private void assertPreco(String esperado, BigDecimal valor) {
        assertEquals(0, new BigDecimal(esperado).compareTo(valor), () -> esperado + " != " + valor);
    }

    private long entrar(HttpTestUtil cliente) throws Exception {
        var email = UUID.randomUUID() + "@example.test";
        assertEquals(201, enviar(cliente, "POST", "/api/auth/cadastro",
                Map.of("nome", "Investidor Teste", "email", email, "senha", "Senha123!")).statusCode());
        var login = enviar(cliente, "POST", "/api/auth/login", Map.of("email", email, "senha", "Senha123!"));
        assertEquals(200, login.statusCode());
        return cliente.dados(login).get("usuario").get("id").asLong();
    }

    private Map<String, Object> pedido(Long ativo, String tipo, int quantidade, String preco) {
        return Map.of("ativo", ativo, "tipo", tipo, "quantidade", quantidade, "preco", preco);
    }

    private JsonNode csrf(HttpTestUtil cliente) throws Exception {
        return cliente.dados(cliente.enviar("GET", "/api/auth/csrf", null, null));
    }

    private HttpResponse<String> enviar(HttpTestUtil cliente, String metodo, String rota, Object corpo) throws Exception {
        return enviar(cliente, metodo, rota, corpo, Map.of());
    }

    private HttpResponse<String> enviar(HttpTestUtil cliente, String metodo, String rota, Object corpo,
                                        Map<String, String> cabecalhos) throws Exception {
        return cliente.enviar(metodo, rota, corpo, csrf(cliente), cabecalhos);
    }
}
