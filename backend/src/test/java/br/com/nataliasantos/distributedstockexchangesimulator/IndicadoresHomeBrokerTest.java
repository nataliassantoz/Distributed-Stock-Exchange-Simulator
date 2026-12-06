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
import java.net.http.HttpResponse;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.datasource.url=jdbc:h2:mem:indicadores_home_broker;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa", "spring.datasource.password="
})
class IndicadoresHomeBrokerTest {
    @LocalServerPort int port;
    @Autowired AtivoRepository ativos;
    @Autowired JdbcTemplate jdbc;

    @Test
    void carteiraMostraPrecoMedioELucroEOAtivoMostraVariacaoEVolume() throws Exception {
        try (var vendedor = new HttpTestUtil(port); var comprador = new HttpTestUtil(port)) {
            long vendedorId = entrar(vendedor, "vendedor.indicadores@example.test");
            long compradorId = entrar(comprador, "comprador.indicadores@example.test");
            long ativo = ativos.save(new Ativo("IND1", "Ativo de indicadores", new BigDecimal("10.00"), 100)).getId();
            jdbc.update("insert into posicao (usuario_id, ativo_id, quantidade) values (?, ?, 20)", vendedorId, ativo);
            jdbc.update("update usuario set saldo_caixa = 1000 where id = ?", compradorId);

            negociar(vendedor, comprador, ativo, 5, 10);
            negociar(vendedor, comprador, ativo, 5, 12);

            var posicao = posicao(comprador, ativo);
            assertEquals(10, posicao.get("quantidade").asInt());
            assertValor("11.00", posicao.get("precoMedio"));
            assertValor("110.00", posicao.get("custoTotal"));
            assertValor("120.00", posicao.get("valorAtual"));
            assertValor("10.00", posicao.get("resultado"));
            assertValor("9.09", posicao.get("resultadoPercentual"));

            var semCusto = posicao(vendedor, ativo);
            assertEquals(10, semCusto.get("quantidade").asInt());
            assertTrue(semCusto.get("precoMedio").isNull());
            assertTrue(semCusto.get("resultado").isNull());
            assertValor("120.00", semCusto.get("valorAtual"));

            var consulta = comprador.dados(comprador.enviar("GET", "/api/ativos?codigo=IND1", null, null)).get(0);
            assertValor("12.00", consulta.get("precoAtual"));
            assertValor("20.00", consulta.get("variacaoPercentual"));
            assertEquals(10, consulta.get("volumeQuantidade").asLong());
            assertValor("110.00", consulta.get("volumeFinanceiro"));
            assertEquals(2, consulta.get("negociacoes").asLong());

            jdbc.update("update usuario set saldo_caixa = saldo_caixa + 1000 where id = ?", vendedorId);
            negociar(comprador, vendedor, ativo, 10, 12);

            for (var restante : comprador.dados(comprador.enviar("GET", "/mercado/investidores/me/ativos", null, null))) {
                assertNotEquals(ativo, restante.get("id").asLong());
            }
            assertNull(jdbc.queryForObject("select preco_medio from posicao where usuario_id = ? and ativo_id = ?",
                    BigDecimal.class, compradorId, ativo));
            var recomprada = posicao(vendedor, ativo);
            assertEquals(20, recomprada.get("quantidade").asInt());
            assertValor("11.00", recomprada.get("precoMedio"));
            assertValor("20.00", recomprada.get("resultado"));

            var recuperacao = vendedor.dados(vendedor.enviar("GET", "/api/conexoes/recuperacao", null, null));
            assertValor("11.00", recuperacao.get("carteira").get(0).get("precoMedio"));
        }
    }

    @Test
    void ativoSemNegociacoesTemVolumeZeroEVariacaoPeloPrecoInicial() throws Exception {
        try (var cliente = new HttpTestUtil(port)) {
            entrar(cliente, "consulta.indicadores@example.test");
            var ativo = new Ativo("IND2", "Ativo parado", new BigDecimal("40.00"), 100);
            ativo.setPrecoAtual(new BigDecimal("30.00"));
            ativos.save(ativo);

            var consulta = cliente.dados(cliente.enviar("GET", "/api/ativos?codigo=IND2", null, null)).get(0);

            assertValor("-25.00", consulta.get("variacaoPercentual"));
            assertEquals(0, consulta.get("volumeQuantidade").asLong());
            assertValor("0.00", consulta.get("volumeFinanceiro"));
            assertEquals(0, consulta.get("negociacoes").asLong());
        }
    }

    private static void assertValor(String esperado, JsonNode valor) {
        assertEquals(0, new BigDecimal(esperado).compareTo(valor.decimalValue()),
                () -> "Esperado " + esperado + ", recebido " + valor);
    }

    private void negociar(HttpTestUtil vendedor, HttpTestUtil comprador, long ativo, int quantidade, int preco)
            throws Exception {
        var venda = enviar(vendedor, "POST", "/ordens", ordem(ativo, "VENDA", quantidade, preco));
        assertEquals(201, venda.statusCode(), venda.body());
        var compra = enviar(comprador, "POST", "/ordens", ordem(ativo, "COMPRA", quantidade, preco));
        assertEquals(201, compra.statusCode(), compra.body());
        assertEquals("EXECUTADA", comprador.dados(compra).get("status").asString());
    }

    private JsonNode posicao(HttpTestUtil cliente, long ativo) throws Exception {
        for (var posicao : cliente.dados(cliente.enviar("GET", "/mercado/investidores/me/ativos", null, null))) {
            if (posicao.get("id").asLong() == ativo) {
                return posicao;
            }
        }
        return fail("Posição não encontrada");
    }

    private long entrar(HttpTestUtil cliente, String email) throws Exception {
        var cadastro = enviar(cliente, "POST", "/api/auth/cadastro",
                Map.of("nome", "Investidor teste", "email", email, "senha", "Senha123!"));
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

    private Map<String, Object> ordem(long ativo, String tipo, int quantidade, int preco) {
        return Map.of("ativo", ativo, "tipo", tipo, "quantidade", quantidade, "preco", preco);
    }
}
