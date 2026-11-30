package br.com.nataliasantos.distributedstockexchangesimulator;

import br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.ativo.Ativo;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.repository.ativo.AtivoRepository;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.repository.ordem.OrdemRepository;
import br.com.nataliasantos.distributedstockexchangesimulator.utils.HttpTestUtil;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.datasource.url=jdbc:h2:mem:ordens;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa", "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=validate"
})
class OrdensTest {
    @LocalServerPort int port;
    @Autowired AtivoRepository ativos;
    @Autowired OrdemRepository ordens;
    @Autowired JdbcTemplate jdbc;

    @Test
    void registraCompraEVendaComInvestidorDaSessao() throws Exception {
        var ativo = criarAtivo();
        try (var client = new HttpTestUtil(port)) {
            long investidor = entrar(client);
            var token = csrf(client);
            long antes = ordens.count();
            assertEquals(409, client.enviar("POST", "/ordens",
                    pedido(ativo.getId(), "COMPRA", 10, "12.50"), token).statusCode());
            assertEquals(409, client.enviar("POST", "/ordens",
                    pedido(ativo.getId(), "VENDA", 10, "12.50"), token).statusCode());
            assertEquals(antes, ordens.count());

            jdbc.update("update usuario set saldo_caixa = 125.00 where id = ?", investidor);
            jdbc.update("insert into posicao (usuario_id, ativo_id, quantidade) values (?, ?, 10)",
                    investidor, ativo.getId());

            for (var tipo : new String[]{"COMPRA", "VENDA"}) {
                var response = client.enviar("POST", "/ordens", Map.of(
                        "ativo", ativo.getId(), "tipo", tipo, "quantidade", 10, "preco", "12.50",
                        "investidor", -1, "status", "EXECUTADA"), token);
                assertEquals(201, response.statusCode(), response.body());
                var dados = client.dados(response);
                assertEquals(investidor, dados.get("investidor").asLong());
                assertEquals("PENDENTE", dados.get("status").asString());
                validarPersistencia(dados.get("id").asLong(), tipo);
                assertEquals(409, client.enviar("POST", "/ordens",
                        pedido(ativo.getId(), tipo, 1, "12.50"), token).statusCode());
            }
            assertEquals(antes + 2, ordens.count());
            assertEquals(new BigDecimal("125.00"), jdbc.queryForObject(
                    "select saldo_caixa from usuario where id = ?", BigDecimal.class, investidor));
            assertEquals(new BigDecimal("125.00"), jdbc.queryForObject(
                    "select saldo_reservado from usuario where id = ?", BigDecimal.class, investidor));
            assertEquals(10, jdbc.queryForObject(
                    "select quantidade from posicao where usuario_id = ? and ativo_id = ?",
                    Integer.class, investidor, ativo.getId()));
            assertEquals(10, jdbc.queryForObject(
                    "select quantidade_reservada from posicao where usuario_id = ? and ativo_id = ?",
                    Integer.class, investidor, ativo.getId()));
            assertEquals(new BigDecimal("20.00"), ativos.findById(ativo.getId()).orElseThrow().getPrecoAtual());
        }
    }

    @Test
    void ordensConcorrentesNaoComprometemOsMesmosRecursos() throws Exception {
        var ativo = criarAtivo();
        try (var client = new HttpTestUtil(port); var executor = Executors.newFixedThreadPool(2)) {
            long investidor = entrar(client);
            var token = csrf(client);
            jdbc.update("update usuario set saldo_caixa = 125.00 where id = ?", investidor);
            jdbc.update("insert into posicao (usuario_id, ativo_id, quantidade) values (?, ?, 10)",
                    investidor, ativo.getId());

            for (var tipo : new String[]{"COMPRA", "VENDA"}) {
                var pedido = pedido(ativo.getId(), tipo, 10, "12.50");
                var largada = new CountDownLatch(2);
                Callable<Integer> enviar = () -> {
                    largada.countDown();
                    assertTrue(largada.await(5, TimeUnit.SECONDS));
                    return client.enviar("POST", "/ordens", pedido, token).statusCode();
                };
                var primeira = executor.submit(enviar);
                var segunda = executor.submit(enviar);
                var status = Stream.of(primeira.get(15, TimeUnit.SECONDS),
                        segunda.get(15, TimeUnit.SECONDS)).sorted().toList();
                assertEquals(List.of(201, 409), status, tipo);
            }

            assertEquals(2, jdbc.queryForObject(
                    "select count(*) from ordem where usuario_id = ? and reserva_ativa",
                    Integer.class, investidor));
        }
    }

    @Test
    void rejeitaDadosInvalidosSemPersistir() throws Exception {
        var ativo = criarAtivo();
        try (var client = new HttpTestUtil(port)) {
            entrar(client);
            var token = csrf(client);
            long antes = ordens.count();
            for (var quantidade : new Object[]{0, -1, "1.5", new BigDecimal("1.5"), 2147483648L}) {
                assertEquals(400, client.enviar("POST", "/ordens", pedido(ativo.getId(), "COMPRA", quantidade, "10"), token).statusCode());
            }
            for (var preco : new String[]{"0", "-1", "1.001", "100000000000000000.00"}) {
                assertEquals(400, client.enviar("POST", "/ordens", pedido(ativo.getId(), "VENDA", 1, preco), token).statusCode());
            }
            assertEquals(400, client.enviar("POST", "/ordens", Map.of(), token).statusCode());
            assertEquals(400, client.enviar("POST", "/ordens", pedido(ativo.getId(), "INVALIDO", 1, "10"), token).statusCode());
            assertEquals(404, client.enviar("POST", "/ordens", pedido(Long.MAX_VALUE, "COMPRA", 1, "10"), token).statusCode());
            assertEquals(antes, ordens.count());
        }
    }

    @Test
    void exigeAutenticacaoECsrf() throws Exception {
        try (var client = new HttpTestUtil(port)) {
            var pedido = pedido(1L, "COMPRA", 1, "10");
            assertEquals(401, client.enviar("POST", "/ordens", pedido, csrf(client)).statusCode());
            entrar(client);
            assertEquals(403, client.enviar("POST", "/ordens", pedido, null).statusCode());
        }
    }

    private Ativo criarAtivo() {
        return ativos.saveAndFlush(new Ativo(UUID.randomUUID().toString().substring(0, 12), "Ativo", new BigDecimal("20.00"), 1000));
    }

    private void validarPersistencia(Long id, String tipo) {
        var persistida = ordens.findById(id).orElseThrow();
        assertEquals(tipo, persistida.getTipo().name());
        assertTrue(persistida.isReservaAtiva());
        assertEquals("PENDENTE", persistida.getStatus().name());
        assertEquals(10, persistida.getQuantidade());
        assertEquals(10, persistida.getQuantidadeRestante());
        assertEquals(new BigDecimal("12.50"), persistida.getPreco());
        assertNotNull(persistida.getDataHora());
    }

    private long entrar(HttpTestUtil client) throws Exception {
        var token = csrf(client);
        var email = UUID.randomUUID() + "@example.com";
        assertEquals(201, client.enviar("POST", "/api/auth/cadastro", Map.of(
                "nome", "Maria Silva", "email", email, "senha", "Senha123!"), token).statusCode());
        var login = client.enviar("POST", "/api/auth/login", Map.of("email", email, "senha", "Senha123!"), token);
        assertEquals(200, login.statusCode());
        return client.dados(login).get("usuario").get("id").asLong();
    }

    private Map<String, Object> pedido(Long ativo, String tipo, Object quantidade, String preco) {
        return Map.of("ativo", ativo, "tipo", tipo, "quantidade", quantidade, "preco", preco);
    }

    private JsonNode csrf(HttpTestUtil client) throws Exception {
        return client.dados(client.enviar("GET", "/api/auth/csrf", null, null));
    }
}
