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
                var forjada = client.enviar("POST", "/ordens", Map.of(
                        "ativo", ativo.getId(), "tipo", tipo, "quantidade", 10, "preco", "12.50",
                        "investidor", -1, "status", "EXECUTADA"), token);
                assertEquals(400, forjada.statusCode(), forjada.body());
                var response = client.enviar("POST", "/ordens", pedido(ativo.getId(), tipo, 10, "12.50"), token);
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

    @Test
    void consultaOfertasDoAtivoPorPrecoESequencia() throws Exception {
        var ativo = criarAtivo().getId();
        var outroAtivo = criarAtivo().getId();
        try (var client = new HttpTestUtil(port)) {
            long investidor = entrar(client);
            var token = csrf(client);
            jdbc.update("update usuario set saldo_caixa = 2000.00 where id = ?", investidor);
            jdbc.update("insert into posicao (usuario_id, ativo_id, quantidade) values (?, ?, 10)",
                    investidor, ativo);

            var vazio = consultarLivro(client, ativo);
            assertEquals(List.of(), ids(vazio.get("compras")));
            assertEquals(List.of(), ids(vazio.get("vendas")));
            assertTrue(vazio.path("bestBid").isNull());
            assertTrue(vazio.path("bestAsk").isNull());

            long primeiraCompra = registrar(client, token, ativo, "COMPRA", "100.00");
            var livro = consultarLivro(client, ativo);
            assertEquals(List.of(primeiraCompra), ids(livro.get("compras")));
            assertEquals(List.of(), ids(livro.get("vendas")));

            long segundaCompra = registrar(client, token, ativo, "COMPRA", "100.00");
            long maiorCompra = registrar(client, token, ativo, "COMPRA", "101.00");
            long primeiraVenda = registrar(client, token, ativo, "VENDA", "105.00");
            long menorVenda = registrar(client, token, ativo, "VENDA", "104.00");
            long segundaVendaNoMesmoPreco = registrar(client, token, ativo, "VENDA", "104.00");
            long cancelada = registrar(client, token, ativo, "COMPRA", "120.00");
            long semReserva = registrar(client, token, ativo, "COMPRA", "130.00");
            long semRestante = registrar(client, token, ativo, "VENDA", "90.00");
            long outraCompra = registrar(client, token, outroAtivo, "COMPRA", "150.00");
            jdbc.update("update ordem set status = 'CANCELADA' where id = ?", cancelada);
            jdbc.update("update ordem set reserva_ativa = false where id = ?", semReserva);
            jdbc.update("update ordem set quantidade_restante = 0 where id = ?", semRestante);
            jdbc.update("update ordem set quantidade_restante = 1 where id = ?", primeiraCompra);

            livro = consultarLivro(client, ativo);
            var compras = livro.get("compras");
            assertEquals(List.of(maiorCompra, primeiraCompra, segundaCompra), ids(compras));
            assertEquals(List.of(menorVenda, segundaVendaNoMesmoPreco, primeiraVenda), ids(livro.get("vendas")));
            assertEquals(1, compras.get(1).get("quantidadeRestante").asInt());
            assertFalse(compras.get(0).has("investidorId"));
            assertEquals(0, new BigDecimal("101.00").compareTo(livro.get("bestBid").decimalValue()));
            assertEquals(0, new BigDecimal("104.00").compareTo(livro.get("bestAsk").decimalValue()));
            var livroOutroAtivo = consultarLivro(client, outroAtivo);
            assertEquals(List.of(outraCompra), ids(livroOutroAtivo.get("compras")));
            assertEquals(0, new BigDecimal("150.00").compareTo(livroOutroAtivo.get("bestBid").decimalValue()));
            assertTrue(livroOutroAtivo.path("bestAsk").isNull());
        }
    }

    @Test
    void executaOrdemParcialmenteEConcluiEmUmaSegundaNegociacao() throws Exception {
        var ativo = criarAtivo();
        try (var comprador = new HttpTestUtil(port); var vendedor = new HttpTestUtil(port)) {
            long idComprador = entrar(comprador);
            long idVendedor = entrar(vendedor);
            var tokenComprador = csrf(comprador);
            var tokenVendedor = csrf(vendedor);
            jdbc.update("update usuario set saldo_caixa = 2000.00 where id = ?", idComprador);
            jdbc.update("insert into posicao (usuario_id, ativo_id, quantidade) values (?, ?, 200)",
                    idVendedor, ativo.getId());

            var respostaCompra = comprador.enviar("POST", "/ordens",
                    pedido(ativo.getId(), "COMPRA", 200, "10.00"), tokenComprador);
            assertEquals(201, respostaCompra.statusCode(), respostaCompra.body());
            long idCompra = comprador.dados(respostaCompra).get("id").asLong();

            for (int restante : List.of(100, 0)) {
                var respostaVenda = vendedor.enviar("POST", "/ordens",
                        pedido(ativo.getId(), "VENDA", 100, "9.00"), tokenVendedor);
                assertEquals(201, respostaVenda.statusCode(), respostaVenda.body());
                assertEquals("EXECUTADA", vendedor.dados(respostaVenda).get("status").asString());

                var compra = ordens.findById(idCompra).orElseThrow();
                assertEquals(restante, compra.getQuantidadeRestante());
                assertEquals(restante > 0, compra.isReservaAtiva());
                assertEquals(restante > 0 ? "PENDENTE" : "EXECUTADA", compra.getStatus().name());

                var livro = consultarLivro(comprador, ativo.getId());
                assertTrue(livro.get("vendas").isEmpty());
                if (restante > 0) {
                    var oferta = livro.get("compras").get(0);
                    assertEquals(idCompra, oferta.get("id").asLong());
                    assertEquals(restante, oferta.get("quantidadeRestante").asInt());
                } else {
                    assertTrue(livro.get("compras").isEmpty());
                }

                assertEquals(BigDecimal.valueOf(restante * 10L).setScale(2), jdbc.queryForObject(
                        "select saldo_reservado from usuario where id = ?", BigDecimal.class, idComprador));
            }

            assertEquals(List.of(100, 100), jdbc.queryForList(
                    "select quantidade from negociacao where ordem_compra_id = ? order by id",
                    Integer.class, idCompra));
            assertEquals(200, jdbc.queryForObject(
                    "select quantidade from posicao where usuario_id = ? and ativo_id = ?",
                    Integer.class, idComprador, ativo.getId()));
        }
    }

    @Test
    void cancelaOrdensSemAfetarOutrasOfertasOuLiberarReservasDuasVezes() throws Exception {
        var ativo = criarAtivo().getId();
        try (var client = new HttpTestUtil(port); var outro = new HttpTestUtil(port);
             var executor = Executors.newFixedThreadPool(2)) {
            long investidor = entrar(client);
            var token = csrf(client);
            jdbc.update("update usuario set saldo_caixa = 100.00 where id = ?", investidor);
            jdbc.update("insert into posicao (usuario_id, ativo_id, quantidade) values (?, ?, 10)",
                    investidor, ativo);

            long compra = registrar(client, token, ativo, "COMPRA", "10.00");
            long outraCompra = registrar(client, token, ativo, "COMPRA", "10.00");
            long venda = registrar(client, token, ativo, "VENDA", "15.00");
            long outraVenda = registrar(client, token, ativo, "VENDA", "15.00");
            var caminhoCompra = "/ordens/" + compra;
            var caminhoVenda = "/ordens/" + venda;

            // Simula uma compra parcialmente executada e a reserva correspondente.
            jdbc.update("update ordem set quantidade_restante = 1 where id = ?", compra);
            jdbc.update("update usuario set saldo_reservado = 30.00 where id = ?", investidor);

            assertEquals(401, outro.enviar("DELETE", caminhoCompra, null, csrf(outro)).statusCode());
            entrar(outro);
            assertEquals(404, outro.enviar("DELETE", caminhoCompra, null, csrf(outro)).statusCode());
            assertEquals(403, client.enviar("DELETE", caminhoCompra, null, null).statusCode());

            var antes = consultarLivro(client, ativo);
            assertEquals(List.of(compra, outraCompra), ids(antes.get("compras")));
            assertEquals(List.of(venda, outraVenda), ids(antes.get("vendas")));

            var largada = new CountDownLatch(2);
            Callable<Integer> cancelar = () -> {
                largada.countDown();
                assertTrue(largada.await(5, TimeUnit.SECONDS));
                return client.enviar("DELETE", caminhoCompra, null, token).statusCode();
            };
            var primeira = executor.submit(cancelar);
            var segunda = executor.submit(cancelar);
            assertEquals(200, primeira.get(15, TimeUnit.SECONDS));
            assertEquals(200, segunda.get(15, TimeUnit.SECONDS));

            var resposta = client.enviar("DELETE", caminhoVenda, null, token);
            assertEquals(200, resposta.statusCode(), resposta.body());
            assertEquals("CANCELADA", client.dados(resposta).get("status").asString());
            assertEquals(200, client.enviar("DELETE", caminhoVenda, null, token).statusCode());

            var livro = consultarLivro(client, ativo);
            assertEquals(List.of(outraCompra), ids(livro.get("compras")));
            assertEquals(List.of(outraVenda), ids(livro.get("vendas")));
            for (long id : List.of(compra, venda)) {
                var persistida = ordens.findById(id).orElseThrow();
                assertEquals("CANCELADA", persistida.getStatus().name());
                assertFalse(persistida.isReservaAtiva());
            }
            assertEquals(1, ordens.findById(compra).orElseThrow().getQuantidadeRestante());
            assertEquals(new BigDecimal("20.00"), jdbc.queryForObject(
                    "select saldo_reservado from usuario where id = ?", BigDecimal.class, investidor));
            assertEquals(2, jdbc.queryForObject(
                    "select quantidade_reservada from posicao where usuario_id = ? and ativo_id = ?",
                    Integer.class, investidor, ativo));
        }
    }

    @Test
    void serializaAdmissaoDeInvestidoresDistintosNoMesmoAtivo() throws Exception {
        var ativo = criarAtivo().getId();
        try (var a = new HttpTestUtil(port); var b = new HttpTestUtil(port);
             var executor = Executors.newFixedThreadPool(2)) {
            jdbc.update("update usuario set saldo_caixa = 100.00 where id in (?, ?)", entrar(a), entrar(b));
            var tokenA = csrf(a);
            var tokenB = csrf(b);
            var largada = new CountDownLatch(2);
            var primeira = executor.submit(() -> registrarEmParalelo(a, tokenA, ativo, largada));
            var segunda = executor.submit(() -> registrarEmParalelo(b, tokenB, ativo, largada));

            var idsRegistrados = List.of(primeira.get(15, TimeUnit.SECONDS), segunda.get(15, TimeUnit.SECONDS));
            var compras = ids(consultarLivro(a, ativo).get("compras"));
            assertEquals(idsRegistrados.stream().sorted().toList(), compras.stream().sorted().toList());
            assertEquals(List.of(1L, 2L), compras.stream()
                    .map(id -> ordens.findById(id).orElseThrow().getSequenciaChegada()).toList());
        }
    }

    @Test
    void validaAcessoEAtivoDaConsultaDoLivro() throws Exception {
        try (var client = new HttpTestUtil(port)) {
            assertEquals(401, client.enviar("GET", caminhoLivro(1L), null, null).statusCode());
            entrar(client);
            assertEquals(400, client.enviar("GET", caminhoLivro(0L), null, null).statusCode());
            assertEquals(404, client.enviar("GET", caminhoLivro(Long.MAX_VALUE), null, null).statusCode());
        }
    }

    private long registrarEmParalelo(HttpTestUtil client, JsonNode token, Long ativo,
                                      CountDownLatch largada) throws Exception {
        largada.countDown();
        assertTrue(largada.await(5, TimeUnit.SECONDS));
        return registrar(client, token, ativo, "COMPRA", "50.00");
    }

    private long registrar(HttpTestUtil client, JsonNode token, Long ativo, String tipo, String preco)
            throws Exception {
        var response = client.enviar("POST", "/ordens", pedido(ativo, tipo, 2, preco), token);
        assertEquals(201, response.statusCode(), response.body());
        return client.dados(response).get("id").asLong();
    }

    private JsonNode consultarLivro(HttpTestUtil client, Long ativo) throws Exception {
        var response = client.enviar("GET", caminhoLivro(ativo), null, null);
        assertEquals(200, response.statusCode(), response.body());
        var livro = client.dados(response);
        assertEquals(ativo, livro.get("ativo").asLong());
        return livro;
    }

    private String caminhoLivro(Long ativo) {
        return "/api/ativos/" + ativo + "/livro-ofertas";
    }

    private List<Long> ids(JsonNode ofertas) {
        return ofertas.valueStream().map(oferta -> oferta.get("id").asLong()).toList();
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
