package br.com.nataliasantos.distributedstockexchangesimulator;

import br.com.nataliasantos.distributedstockexchangesimulator.core.observabilidade.RastroOrdem;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.ativo.Ativo;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.repository.ativo.AtivoRepository;
import br.com.nataliasantos.distributedstockexchangesimulator.utils.HttpTestUtil;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.*;

@ExtendWith(OutputCaptureExtension.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.datasource.url=jdbc:h2:mem:observabilidade;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa", "spring.datasource.password=",
        "logging.structured.format.console=logstash"
})
class ObservabilidadeTest {
    private static final JsonMapper JSON = JsonMapper.builder().build();

    @LocalServerPort int port;
    @Autowired AtivoRepository ativos;
    @Autowired JdbcTemplate jdbc;

    @Test
    void cicloDeVidaDaOrdemFicaRegistradoEmLogsEstruturadosERastreavel(CapturedOutput saida) throws Exception {
        var ativo = ativos.save(new Ativo("OBS3", "Ativo observado", new BigDecimal("20.00"), 1000));
        try (var vendedor = new HttpTestUtil(port); var comprador = new HttpTestUtil(port)) {
            long idVendedor = entrar(vendedor);
            long idComprador = entrar(comprador);
            jdbc.update("update usuario set saldo_caixa = 1000.00 where id = ?", idComprador);
            jdbc.update("insert into posicao (usuario_id, ativo_id, quantidade) values (?, ?, 10)", idVendedor, ativo.getId());

            var venda = enviar(vendedor, "POST", "/ordens", pedido(ativo.getId(), "VENDA", 5, "20.00"), Map.of());
            assertEquals(201, venda.statusCode(), venda.body());
            var ordemVenda = vendedor.dados(venda);
            var rastreioVenda = ordemVenda.get("rastreio").asString();
            assertTrue(rastreioVenda.matches("ORD-[0-9A-F]{16}"), rastreioVenda);

            var socket = comprador.conectarWebSocket("/ws/mercado", new WebSocket.Listener() {});
            aguardar(() -> jdbc.queryForObject("select count(*) from conexao_cliente where usuario_id = ? and desconectada_em is null",
                    Integer.class, idComprador) == 1);

            var correlacao = "teste-correlacao-" + UUID.randomUUID().toString().substring(0, 8);
            var compra = enviar(comprador, "POST", "/ordens", pedido(ativo.getId(), "COMPRA", 3, "20.00"),
                    Map.of("X-Correlation-Id", correlacao));
            assertEquals(201, compra.statusCode(), compra.body());
            assertEquals(correlacao, compra.headers().firstValue("X-Correlation-Id").orElseThrow());
            var ordemCompra = comprador.dados(compra);
            var rastreioCompra = ordemCompra.get("rastreio").asString();

            aguardar(() -> eventos(saida, rastreioCompra).contains("CLIENTS_NOTIFIED"));
            assertEquals(List.of("ORDER_RECEIVED", "RESERVE_CREATED", "ORDER_REGISTERED", "MATCH_FOUND",
                    "TRADE_EXECUTED", "ORDER_FILLED", "CLIENTS_NOTIFIED"), eventos(saida, rastreioCompra));
            for (var linha : linhas(saida, rastreioCompra)) {
                assertEquals(correlacao, linha.get("correlacaoId").asString(), linha.toString());
                assertEquals(RastroOrdem.LOGGER, linha.get("logger_name").asString());
                assertTrue(linha.get("message").asString().contains(rastreioCompra));
                if (!"ORDER_RECEIVED".equals(linha.get("evento").asString())) {
                    assertEquals(ordemCompra.get("id").asLong(), linha.get("ordemId").asLong());
                }
            }
            var negocio = linhas(saida, rastreioCompra).stream()
                    .filter(linha -> "TRADE_EXECUTED".equals(linha.get("evento").asString())).findFirst().orElseThrow();
            assertEquals(rastreioVenda, negocio.get("rastreioContraparte").asString());
            assertEquals(3, negocio.get("quantidade").asInt());
            var notificacao = linhas(saida, rastreioCompra).getLast();
            assertTrue(notificacao.get("entregue").asBoolean());
            assertEquals(1, notificacao.get("conexoes").asInt());

            var cancelamento = enviar(vendedor, "DELETE", "/ordens/" + ordemVenda.get("id").asLong(), null, Map.of());
            assertEquals(200, cancelamento.statusCode(), cancelamento.body());
            aguardar(() -> eventos(saida, rastreioVenda).stream().filter("CLIENTS_NOTIFIED"::equals).count() == 3);
            assertEquals(List.of("ORDER_RECEIVED", "RESERVE_CREATED", "ORDER_REGISTERED", "ORDER_BOOKED",
                    "CLIENTS_NOTIFIED", "TRADE_EXECUTED", "ORDER_PARTIALLY_FILLED", "CLIENTS_NOTIFIED",
                    "CANCEL_REQUESTED", "RESERVE_RELEASED", "ORDER_CANCELLED", "CLIENTS_NOTIFIED"),
                    eventos(saida, rastreioVenda));
            assertFalse(linhas(saida, rastreioVenda).get(4).get("entregue").asBoolean());

            var rastreamento = vendedor.dados(enviar(vendedor, "GET",
                    "/ordens/" + ordemVenda.get("id").asLong() + "/rastreamento", null, Map.of()));
            assertEquals("eventos", rastreamento.get("origem").asString());
            assertEquals(rastreioVenda, rastreamento.get("rastreio").asString());
            assertEquals("CANCELADA", rastreamento.get("status").asString());
            assertEquals(eventos(saida, rastreioVenda), rastreamento.get("etapas").valueStream()
                    .map(etapa -> etapa.get("etapa").asString()).toList());
            assertEquals(2, rastreamento.get("etapas").get(6).get("detalhes").get("quantidadeRestante").asInt());
            assertFalse(rastreamento.get("etapas").get(0).get("descricao").asString().isBlank());

            assertEquals(404, enviar(comprador, "GET", "/ordens/" + ordemVenda.get("id").asLong() + "/rastreamento",
                    null, Map.of()).statusCode());
            socket.abort();
        }
    }

    @Test
    void ordemRecusadaEReenvioFicamRegistradosComMotivo(CapturedOutput saida) throws Exception {
        var ativo = ativos.save(new Ativo("REC3", "Ativo recusado", new BigDecimal("10.00"), 1000));
        try (var cliente = new HttpTestUtil(port)) {
            long investidor = entrar(cliente);
            jdbc.update("update usuario set saldo_caixa = 50.00 where id = ?", investidor);

            var recusada = enviar(cliente, "POST", "/ordens", pedido(ativo.getId(), "COMPRA", 100, "10.00"), Map.of());
            assertEquals(409, recusada.statusCode());
            var correlacao = recusada.headers().firstValue("X-Correlation-Id").orElseThrow();
            var rejeicao = linhasDoLogger(saida).stream()
                    .filter(linha -> correlacao.equals(texto(linha, "correlacaoId")))
                    .toList();
            assertEquals(List.of("ORDER_RECEIVED", "ORDER_REJECTED"), rejeicao.stream()
                    .map(linha -> linha.get("evento").asString()).toList());
            assertEquals("WARN", rejeicao.get(1).get("level").asString());
            assertEquals(409, rejeicao.get(1).get("status").asInt());
            assertEquals("Saldo disponível insuficiente para a compra", rejeicao.get(1).get("motivo").asString());

            var chave = Map.of("Idempotency-Key", UUID.randomUUID().toString());
            var primeira = enviar(cliente, "POST", "/ordens", pedido(ativo.getId(), "COMPRA", 2, "10.00"), chave);
            assertEquals(201, primeira.statusCode());
            var rastreio = cliente.dados(primeira).get("rastreio").asString();
            assertEquals(200, enviar(cliente, "POST", "/ordens", pedido(ativo.getId(), "COMPRA", 2, "10.00"), chave).statusCode());
            assertTrue(eventos(saida, rastreio).contains("ORDER_DUPLICATE"));

            jdbc.update("update ordem set rastreio = 'ORD-SEM-EVENTOS' where rastreio = ?", rastreio);
            var reconstruido = cliente.dados(enviar(cliente, "GET",
                    "/ordens/" + cliente.dados(primeira).get("id").asLong() + "/rastreamento", null, Map.of()));
            assertEquals("banco", reconstruido.get("origem").asString());
            assertEquals(List.of("ORDER_REGISTERED", "ORDER_BOOKED"), reconstruido.get("etapas").valueStream()
                    .map(etapa -> etapa.get("etapa").asString()).toList());

            var vendedor = new HttpTestUtil(port);
            long idVendedor = entrar(vendedor);
            jdbc.update("insert into posicao (usuario_id, ativo_id, quantidade) values (?, ?, 5)", idVendedor, ativo.getId());
            assertEquals(201, enviar(vendedor, "POST", "/ordens", pedido(ativo.getId(), "VENDA", 2, "10.00"), Map.of()).statusCode());
            vendedor.close();
            var misto = cliente.dados(enviar(cliente, "GET",
                    "/ordens/" + cliente.dados(primeira).get("id").asLong() + "/rastreamento", null, Map.of()));
            assertEquals("misto", misto.get("origem").asString());
            assertEquals(List.of("ORDER_REGISTERED", "TRADE_EXECUTED", "ORDER_FILLED", "CLIENTS_NOTIFIED"),
                    misto.get("etapas").valueStream().map(etapa -> etapa.get("etapa").asString()).toList());
        }
    }

    @Test
    void monitorEMetricasExpoemProcessamentoETempoReal() throws Exception {
        var ativo = ativos.save(new Ativo("MON3", "Ativo monitorado", new BigDecimal("30.00"), 1000));
        try (var vendedor = new HttpTestUtil(port); var comprador = new HttpTestUtil(port)) {
            long idVendedor = entrar(vendedor);
            long idComprador = entrar(comprador);
            jdbc.update("update usuario set saldo_caixa = 1000.00 where id = ?", idComprador);
            jdbc.update("insert into posicao (usuario_id, ativo_id, quantidade) values (?, ?, 10)", idVendedor, ativo.getId());
            var socket = comprador.conectarWebSocket("/ws/mercado", new WebSocket.Listener() {});

            assertEquals(201, enviar(vendedor, "POST", "/ordens", pedido(ativo.getId(), "VENDA", 4, "30.00"), Map.of()).statusCode());
            assertEquals(201, enviar(comprador, "POST", "/ordens", pedido(ativo.getId(), "COMPRA", 4, "30.00"), Map.of()).statusCode());
            assertEquals(409, enviar(comprador, "POST", "/ordens", pedido(ativo.getId(), "COMPRA", 1000, "30.00"), Map.of()).statusCode());

            aguardar(() -> {
                try {
                    return comprador.dados(enviar(comprador, "GET", "/api/monitoramento", null, Map.of()))
                            .get("tempoReal").get("conexoesAbertas").asLong() >= 1;
                } catch (Exception erro) {
                    return false;
                }
            });
            var resumo = comprador.dados(enviar(comprador, "GET", "/api/monitoramento", null, Map.of()));
            assertTrue(resumo.get("ordens").get("aceitas").asLong() >= 2, resumo.toString());
            assertTrue(resumo.get("ordens").get("recusadas").asLong() >= 1, resumo.toString());
            assertTrue(resumo.get("negociacoes").get("executadas").asLong() >= 1, resumo.toString());
            assertTrue(resumo.get("negociacoes").get("volumeFinanceiro").decimalValue().compareTo(new BigDecimal("120")) >= 0);
            assertTrue(resumo.get("envioDeOrdens").get("amostras").asLong() >= 2);
            assertTrue(resumo.get("envioDeOrdens").get("p95Ms").asDouble() > 0, resumo.toString());
            assertTrue(resumo.get("tempoReal").get("investidoresConectados").asLong() >= 1);
            assertTrue(resumo.get("tempoReal").get("mensagensDeOrdens").asLong() >= 1);
            assertTrue(resumo.get("tempoAtivoSegundos").asLong() >= 0);
            assertTrue(resumo.get("recursos").get("memoriaUsadaMb").asLong() > 0);

            var metrica = enviar(comprador, "GET", "/actuator/metrics/mercado.ordens.processamento", null, Map.of());
            assertEquals(200, metrica.statusCode());
            assertTrue(metrica.body().contains("operacao"));
            socket.abort();

            try (var anonimo = new HttpTestUtil(port)) {
                assertEquals(401, anonimo.enviar("GET", "/api/monitoramento", null, null).statusCode());
                assertEquals(401, anonimo.enviar("GET", "/actuator/metrics", null, null).statusCode());
            }
        }
    }

    private List<JsonNode> linhasDoLogger(CapturedOutput saida) {
        return saida.getOut().lines()
                .filter(linha -> linha.startsWith("{") && linha.contains("\"" + RastroOrdem.LOGGER + "\""))
                .map(JSON::readTree)
                .filter(linha -> RastroOrdem.LOGGER.equals(texto(linha, "logger_name")))
                .toList();
    }

    private List<JsonNode> linhas(CapturedOutput saida, String rastreio) {
        return linhasDoLogger(saida).stream().filter(linha -> rastreio.equals(texto(linha, "rastreio"))).toList();
    }

    private List<String> eventos(CapturedOutput saida, String rastreio) {
        return linhas(saida, rastreio).stream().map(linha -> linha.get("evento").asString()).toList();
    }

    private static String texto(JsonNode linha, String campo) {
        var valor = linha.get(campo);
        return valor == null ? null : valor.asString();
    }

    private void aguardar(BooleanSupplier condicao) throws InterruptedException {
        long limite = System.currentTimeMillis() + 5_000;
        while (!condicao.getAsBoolean()) {
            if (System.currentTimeMillis() > limite) fail("Condição não atingida em 5 s");
            Thread.sleep(50);
        }
    }

    private long entrar(HttpTestUtil cliente) throws Exception {
        var email = UUID.randomUUID() + "@example.test";
        assertEquals(201, enviar(cliente, "POST", "/api/auth/cadastro",
                Map.of("nome", "Investidor Teste", "email", email, "senha", "Senha123!"), Map.of()).statusCode());
        var login = enviar(cliente, "POST", "/api/auth/login", Map.of("email", email, "senha", "Senha123!"), Map.of());
        assertEquals(200, login.statusCode());
        return cliente.dados(login).get("usuario").get("id").asLong();
    }

    private Map<String, Object> pedido(Long ativo, String tipo, int quantidade, String preco) {
        return Map.of("ativo", ativo, "tipo", tipo, "quantidade", quantidade, "preco", preco);
    }

    private HttpResponse<String> enviar(HttpTestUtil cliente, String metodo, String rota, Object corpo,
                                        Map<String, String> cabecalhos) throws Exception {
        var csrf = cliente.dados(cliente.enviar("GET", "/api/auth/csrf", null, null));
        return cliente.enviar(metodo, rota, corpo, csrf, cabecalhos);
    }
}
