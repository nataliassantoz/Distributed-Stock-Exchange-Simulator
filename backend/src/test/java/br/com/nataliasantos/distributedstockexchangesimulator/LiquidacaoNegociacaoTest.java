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

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.datasource.url=jdbc:h2:mem:liquidacao;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa", "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=validate"
})
class LiquidacaoNegociacaoTest {
    @LocalServerPort int port;
    @Autowired AtivoRepository ativos;
    @Autowired JdbcTemplate jdbc;

    @Test
    void liquidaCompraEVendaAtualizandoSaldosCarteirasEConsultas() throws Exception {
        var ativo = criarAtivo();
        try (var comprador = new HttpTestUtil(port); var vendedor = new HttpTestUtil(port)) {
            long idComprador = entrar(comprador);
            long idVendedor = entrar(vendedor);
            depositar(idComprador, "5000.00");
            depositar(idVendedor, "500.00");
            darAcoes(idVendedor, ativo, 300);

            var venda = registrar(vendedor, ativo, "VENDA", 100, "10.00");
            assertEquals("PENDENTE", venda.get("status").asString());
            assertEquals(100, venda.get("quantidadeRestante").asInt());
            assertEquals(ativo.getTicker(), venda.get("codigoAtivo").asString());

            var compra = registrar(comprador, ativo, "COMPRA", 100, "10.00");
            assertEquals("EXECUTADA", compra.get("status").asString());
            assertEquals(0, compra.get("quantidadeRestante").asInt());

            assertSaldo(comprador, "4000.00", "0.00", "4000.00");
            assertSaldo(vendedor, "1500.00", "0.00", "1500.00");
            assertPosicao(comprador, ativo, 100, 0);
            assertPosicao(vendedor, ativo, 200, 0);
            assertEquals(new BigDecimal("10.00"), ativos.findById(ativo.getId()).orElseThrow().getPrecoAtual());

            var ordensVendedor = consultar(vendedor, "/ordens");
            assertEquals(venda.get("id").asLong(), ordensVendedor.get(0).get("id").asLong());
            assertEquals("EXECUTADA", ordensVendedor.get(0).get("status").asString());
            assertEquals(0, ordensVendedor.get(0).get("quantidadeRestante").asInt());

            var negociacoesComprador = consultar(comprador, "/mercado/investidores/me/negociacoes");
            assertEquals(1, negociacoesComprador.size());
            assertEquals("COMPRA", negociacoesComprador.get(0).get("lado").asString());
            assertEquals(compra.get("id").asLong(), negociacoesComprador.get(0).get("ordem").asLong());
            assertEquals(0, new BigDecimal("1000.00").compareTo(negociacoesComprador.get(0).get("valor").decimalValue()));
            assertEquals("VENDA", consultar(vendedor, "/mercado/investidores/me/negociacoes").get(0).get("lado").asString());

            var fita = consultar(comprador, "/api/ativos/" + ativo.getId() + "/negociacoes");
            assertEquals(1, fita.size());
            assertEquals(100, fita.get(0).get("quantidade").asInt());
            assertEquals(0, new BigDecimal("10.00").compareTo(fita.get(0).get("preco").decimalValue()));
            assertFalse(fita.get(0).has("ordem"));
        }
    }

    @Test
    void compraExecutaPeloPrecoDoLivroELiberaADiferencaDaReserva() throws Exception {
        var ativo = criarAtivo();
        try (var comprador = new HttpTestUtil(port); var vendedor = new HttpTestUtil(port)) {
            long idComprador = entrar(comprador);
            long idVendedor = entrar(vendedor);
            depositar(idComprador, "1000.00");
            darAcoes(idVendedor, ativo, 4);

            registrar(vendedor, ativo, "VENDA", 4, "95.00");
            var compra = registrar(comprador, ativo, "COMPRA", 10, "100.00");

            assertEquals("PENDENTE", compra.get("status").asString());
            assertEquals(6, compra.get("quantidadeRestante").asInt());
            assertSaldo(comprador, "620.00", "600.00", "20.00");
            assertSaldo(vendedor, "380.00", "0.00", "380.00");
            assertPosicao(comprador, ativo, 4, 0);
            assertEquals(new BigDecimal("95.00"), ativos.findById(ativo.getId()).orElseThrow().getPrecoAtual());
        }
    }

    @Test
    void respeitaPrioridadeDePrecoETempoEPreservaOfertaPropria() throws Exception {
        var ativo = criarAtivo();
        try (var comprador = new HttpTestUtil(port); var vendedor = new HttpTestUtil(port)) {
            long idComprador = entrar(comprador);
            long idVendedor = entrar(vendedor);
            depositar(idComprador, "1000.00");
            darAcoes(idComprador, ativo, 1);
            darAcoes(idVendedor, ativo, 3);

            long propria = registrar(comprador, ativo, "VENDA", 1, "94.00").get("id").asLong();
            long cara = registrar(vendedor, ativo, "VENDA", 1, "96.00").get("id").asLong();
            long primeiraBarata = registrar(vendedor, ativo, "VENDA", 1, "95.00").get("id").asLong();
            long segundaBarata = registrar(vendedor, ativo, "VENDA", 1, "95.00").get("id").asLong();

            var compra = registrar(comprador, ativo, "COMPRA", 2, "100.00");
            assertEquals("EXECUTADA", compra.get("status").asString());

            assertEquals(List.of(primeiraBarata, segundaBarata), jdbc.queryForList(
                    "select ordem_venda_id from negociacao where ordem_compra_id = ? order by id",
                    Long.class, compra.get("id").asLong()));
            var livro = consultar(comprador, "/api/ativos/" + ativo.getId() + "/livro-ofertas");
            assertEquals(List.of(propria, cara), livro.get("vendas").valueStream()
                    .map(oferta -> oferta.get("id").asLong()).toList());
            assertSaldo(comprador, "810.00", "0.00", "810.00");
        }
    }

    @Test
    void ordemSemPrecoCompativelFicaPendenteComReservaIntegral() throws Exception {
        var ativo = criarAtivo();
        try (var comprador = new HttpTestUtil(port); var vendedor = new HttpTestUtil(port)) {
            long idComprador = entrar(comprador);
            long idVendedor = entrar(vendedor);
            depositar(idComprador, "1000.00");
            darAcoes(idVendedor, ativo, 10);

            registrar(vendedor, ativo, "VENDA", 10, "95.00");
            var compra = registrar(comprador, ativo, "COMPRA", 10, "94.00");

            assertEquals("PENDENTE", compra.get("status").asString());
            assertEquals(10, compra.get("quantidadeRestante").asInt());
            assertSaldo(comprador, "1000.00", "940.00", "60.00");
            assertPosicao(vendedor, ativo, 10, 10);
            assertEquals(0, jdbc.queryForObject("select count(*) from negociacao n join ordem o on o.id = n.ordem_compra_id where o.ativo_id = ?",
                    Integer.class, ativo.getId()));
            assertTrue(consultar(comprador, "/api/ativos/" + ativo.getId() + "/negociacoes").isEmpty());
        }
    }

    @Test
    void consultasExigemAutenticacaoEAtivoExistente() throws Exception {
        try (var client = new HttpTestUtil(port)) {
            for (var caminho : List.of("/ordens", "/mercado/investidores/me/saldo",
                    "/mercado/investidores/me/negociacoes", "/api/ativos/1/negociacoes")) {
                assertEquals(401, client.enviar("GET", caminho, null, null).statusCode(), caminho);
            }
            entrar(client);
            assertEquals(404, client.enviar("GET", "/api/ativos/" + Long.MAX_VALUE + "/negociacoes", null, null).statusCode());
            assertEquals(400, client.enviar("GET", "/api/ativos/0/negociacoes", null, null).statusCode());
            assertTrue(consultar(client, "/ordens").isEmpty());
            assertTrue(consultar(client, "/mercado/investidores/me/negociacoes").isEmpty());
        }
    }

    private void assertSaldo(HttpTestUtil client, String caixa, String reservado, String disponivel) throws Exception {
        var saldo = consultar(client, "/mercado/investidores/me/saldo");
        assertEquals(0, new BigDecimal(caixa).compareTo(saldo.get("saldoCaixa").decimalValue()), saldo.toString());
        assertEquals(0, new BigDecimal(reservado).compareTo(saldo.get("saldoReservado").decimalValue()), saldo.toString());
        assertEquals(0, new BigDecimal(disponivel).compareTo(saldo.get("saldoDisponivel").decimalValue()), saldo.toString());
    }

    private void assertPosicao(HttpTestUtil client, Ativo ativo, int quantidade, int reservada) throws Exception {
        var posicao = consultar(client, "/mercado/investidores/me/ativos").valueStream()
                .filter(item -> item.get("id").asLong() == ativo.getId())
                .findFirst().orElseThrow();
        assertEquals(ativo.getTicker(), posicao.get("codigo").asString());
        assertEquals(quantidade, posicao.get("quantidade").asInt());
        assertEquals(reservada, posicao.get("quantidadeReservada").asInt());
    }

    private JsonNode registrar(HttpTestUtil client, Ativo ativo, String tipo, int quantidade, String preco)
            throws Exception {
        var response = client.enviar("POST", "/ordens", Map.of("ativo", ativo.getId(), "tipo", tipo,
                "quantidade", quantidade, "preco", preco), csrf(client));
        assertEquals(201, response.statusCode(), response.body());
        return client.dados(response);
    }

    private JsonNode consultar(HttpTestUtil client, String caminho) throws Exception {
        var response = client.enviar("GET", caminho, null, null);
        assertEquals(200, response.statusCode(), response.body());
        return client.dados(response);
    }

    private void depositar(long investidor, String valor) {
        jdbc.update("update usuario set saldo_caixa = ? where id = ?", new BigDecimal(valor), investidor);
    }

    private void darAcoes(long investidor, Ativo ativo, int quantidade) {
        jdbc.update("insert into posicao (usuario_id, ativo_id, quantidade) values (?, ?, ?)",
                investidor, ativo.getId(), quantidade);
    }

    private Ativo criarAtivo() {
        return ativos.saveAndFlush(new Ativo(UUID.randomUUID().toString().substring(0, 12), "Ativo",
                new BigDecimal("20.00"), 1000));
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

    private JsonNode csrf(HttpTestUtil client) throws Exception {
        return client.dados(client.enviar("GET", "/api/auth/csrf", null, null));
    }
}
