package br.com.nataliasantos.distributedstockexchangesimulator;

import br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.ativo.Ativo;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.repository.ativo.AtivoRepository;
import br.com.nataliasantos.distributedstockexchangesimulator.utils.HttpTestUtil;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.net.CookieManager;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class PersistenciaReinicioTest {
    private static final String SENHA = "Senha123!";

    @TempDir Path pasta;

    @Test
    void ordensNegociacoesSaldoCarteiraESessaoSobrevivemAoReinicio() throws Exception {
        var url = "jdbc:h2:file:" + pasta.resolve("bolsa").toAbsolutePath() + ";MODE=PostgreSQL";
        var cookiesVendedor = new CookieManager();
        var cookiesComprador = new CookieManager();
        long ativo;
        long vendaId;
        long compraPendenteId;
        Map<String, JsonNode> antesVendedor;
        Map<String, JsonNode> antesComprador;

        try (var aplicacao = iniciar(url)) {
            int porta = porta(aplicacao);
            var jdbc = aplicacao.getBean(JdbcTemplate.class);
            try (var vendedor = new HttpTestUtil(porta, cookiesVendedor);
                 var comprador = new HttpTestUtil(porta, cookiesComprador)) {
                long vendedorId = entrar(vendedor, "persistencia.vendedor@example.test");
                long compradorId = entrar(comprador, "persistencia.comprador@example.test");
                ativo = aplicacao.getBean(AtivoRepository.class)
                        .save(new Ativo("PRS3", "Ativo persistente", new BigDecimal("20.00"), 100)).getId();
                jdbc.update("insert into posicao (usuario_id, ativo_id, quantidade) values (?, ?, 10)", vendedorId, ativo);
                jdbc.update("update usuario set saldo_caixa = 500 where id = ?", compradorId);

                var venda = enviar(vendedor, "POST", "/ordens", ordem(ativo, "VENDA", 10, 20));
                assertEquals(201, venda.statusCode(), venda.body());
                vendaId = vendedor.dados(venda).get("id").asLong();
                var compra = enviar(comprador, "POST", "/ordens", ordem(ativo, "COMPRA", 4, 20));
                assertEquals("EXECUTADA", comprador.dados(compra).get("status").asString());
                var pendente = enviar(comprador, "POST", "/ordens", ordem(ativo, "COMPRA", 3, 15));
                assertEquals("PENDENTE", comprador.dados(pendente).get("status").asString());
                compraPendenteId = comprador.dados(pendente).get("id").asLong();

                antesVendedor = estado(vendedor, ativo);
                antesComprador = estado(comprador, ativo);
            }
        }

        try (var aplicacao = iniciar(url)) {
            int porta = porta(aplicacao);
            try (var vendedor = new HttpTestUtil(porta, cookiesVendedor);
                 var comprador = new HttpTestUtil(porta, cookiesComprador)) {
                assertEquals(antesVendedor, estado(vendedor, ativo));
                assertEquals(antesComprador, estado(comprador, ativo));

                var saldo = antesComprador.get("saldo");
                assertEquals(0, new BigDecimal("420.00").compareTo(saldo.get("saldoCaixa").decimalValue()));
                assertEquals(0, new BigDecimal("45.00").compareTo(saldo.get("saldoReservado").decimalValue()));
                var livro = antesComprador.get("livro");
                assertEquals(vendaId, livro.get("vendas").get(0).get("id").asLong());
                assertEquals(6, livro.get("vendas").get(0).get("quantidadeRestante").asInt());
                assertEquals(compraPendenteId, livro.get("compras").get(0).get("id").asLong());
                assertEquals(1, antesComprador.get("negociacoes").size());

                var compra = enviar(comprador, "POST", "/ordens", ordem(ativo, "COMPRA", 6, 20));
                assertEquals(201, compra.statusCode(), compra.body());
                assertEquals("EXECUTADA", comprador.dados(compra).get("status").asString());
                var ordensVendedor = vendedor.dados(vendedor.enviar("GET", "/ordens", null, null));
                assertEquals("EXECUTADA", buscar(ordensVendedor, vendaId).get("status").asString());
                var carteira = comprador.dados(comprador.enviar("GET", "/mercado/investidores/me/ativos", null, null));
                assertEquals(10, carteira.get(0).get("quantidade").asInt());
                var negocios = comprador.dados(comprador.enviar("GET", "/mercado/investidores/me/negociacoes", null, null));
                assertEquals(2, negocios.size());
            }
        }
    }

    private ConfigurableApplicationContext iniciar(String url) {
        return new SpringApplicationBuilder(DistributedStockExchangeSimulatorApplication.class)
                .run("--server.port=0", "--spring.datasource.url=" + url,
                        "--spring.datasource.username=sa", "--spring.datasource.password=");
    }

    private int porta(ConfigurableApplicationContext aplicacao) {
        return Integer.parseInt(aplicacao.getEnvironment().getRequiredProperty("local.server.port"));
    }

    private Map<String, JsonNode> estado(HttpTestUtil cliente, long ativo) throws Exception {
        var estado = new LinkedHashMap<String, JsonNode>();
        estado.put("sessao", consultar(cliente, "/api/sessoes/atual"));
        estado.put("saldo", consultar(cliente, "/mercado/investidores/me/saldo"));
        estado.put("carteira", consultar(cliente, "/mercado/investidores/me/ativos"));
        estado.put("ordens", consultar(cliente, "/ordens"));
        estado.put("negociacoes", consultar(cliente, "/mercado/investidores/me/negociacoes"));
        estado.put("livro", consultar(cliente, "/api/ativos/" + ativo + "/livro-ofertas"));
        estado.put("ultimosNegocios", consultar(cliente, "/api/ativos/" + ativo + "/negociacoes"));
        return estado;
    }

    private JsonNode consultar(HttpTestUtil cliente, String rota) throws Exception {
        var resposta = cliente.enviar("GET", rota, null, null);
        assertEquals(200, resposta.statusCode(), rota + " " + resposta.body());
        return cliente.dados(resposta);
    }

    private JsonNode buscar(JsonNode lista, long id) {
        for (var item : lista) {
            if (item.get("id").asLong() == id) return item;
        }
        return fail("Ordem " + id + " não encontrada");
    }

    private long entrar(HttpTestUtil cliente, String email) throws Exception {
        var cadastro = enviar(cliente, "POST", "/api/auth/cadastro",
                Map.of("nome", "Investidor persistente", "email", email, "senha", SENHA));
        assertEquals(201, cadastro.statusCode(), cadastro.body());
        var login = enviar(cliente, "POST", "/api/auth/login", Map.of("email", email, "senha", SENHA));
        assertEquals(200, login.statusCode(), login.body());
        return cliente.dados(cadastro).get("id").asLong();
    }

    private HttpResponse<String> enviar(HttpTestUtil cliente, String metodo, String rota, Object corpo) throws Exception {
        var csrf = cliente.enviar("GET", "/api/auth/csrf", null, null);
        assertEquals(200, csrf.statusCode());
        return cliente.enviar(metodo, rota, corpo, cliente.dados(csrf));
    }

    private Map<String, Object> ordem(long ativo, String tipo, int quantidade, int preco) {
        return Map.of("ativo", ativo, "tipo", tipo, "quantidade", quantidade, "preco", preco);
    }
}
