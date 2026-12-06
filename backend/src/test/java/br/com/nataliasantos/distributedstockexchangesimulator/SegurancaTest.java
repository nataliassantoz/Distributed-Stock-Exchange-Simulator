package br.com.nataliasantos.distributedstockexchangesimulator;

import br.com.nataliasantos.distributedstockexchangesimulator.core.seguranca.AuditoriaSeguranca;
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
import java.net.URI;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.*;

@ExtendWith(OutputCaptureExtension.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.datasource.url=jdbc:h2:mem:seguranca;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa", "spring.datasource.password=",
        "logging.structured.format.console=logstash",
        "seguranca.login.bloqueio=2s"
})
class SegurancaTest {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String SENHA = "Senha123!";

    @LocalServerPort int port;
    @Autowired AtivoRepository ativos;
    @Autowired JdbcTemplate jdbc;

    @Test
    void investidorSoAlteraOsProprioSaldoCarteiraEOrdens(CapturedOutput saida) throws Exception {
        var ativo = ativos.save(new Ativo("SEG3", "Ativo protegido", new BigDecimal("50.00"), 1000));
        try (var ana = new HttpTestUtil(port); var bruno = new HttpTestUtil(port)) {
            long idAna = entrar(ana, novoEmail());
            long idBruno = entrar(bruno, novoEmail());
            jdbc.update("update usuario set saldo_caixa = 1000.00 where id = ?", idAna);
            jdbc.update("update usuario set saldo_caixa = 500.00 where id = ?", idBruno);
            jdbc.update("insert into posicao (usuario_id, ativo_id, quantidade) values (?, ?, 10)", idBruno, ativo.getId());

            var venda = enviar(bruno, "POST", "/ordens", pedido(ativo.getId(), "VENDA", 5, "50.00"));
            assertEquals(201, venda.statusCode(), venda.body());
            long ordemBruno = bruno.dados(venda).get("id").asLong();

            var mensagensAna = new CopyOnWriteArrayList<String>();
            var socketAna = ana.conectarWebSocket("/ws/mercado", new WebSocket.Listener() {
                @Override
                public CompletionStage<?> onText(WebSocket websocket, CharSequence texto, boolean ultima) {
                    mensagensAna.add(texto.toString());
                    websocket.request(1);
                    return null;
                }
            });

            var comInvestidor = new java.util.HashMap<String, Object>(pedido(ativo.getId(), "COMPRA", 1, "10.00"));
            comInvestidor.put("investidor", idBruno);
            var saldoAlheio = enviar(ana, "POST", "/ordens", comInvestidor);
            assertEquals(400, saldoAlheio.statusCode());
            assertTrue(saldoAlheio.body().contains("investidor"), saldoAlheio.body());

            var comSaldo = new java.util.HashMap<String, Object>(pedido(ativo.getId(), "COMPRA", 1, "10.00"));
            comSaldo.put("saldoCaixa", "999999.00");
            assertEquals(400, enviar(ana, "POST", "/ordens", comSaldo).statusCode());
            assertEquals(405, enviar(ana, "PATCH", "/mercado/investidores/me/saldo", Map.of("saldoCaixa", "999999.00")).statusCode());
            assertEquals(404, enviar(ana, "GET", "/mercado/investidores/" + idBruno + "/saldo", null).statusCode());
            assertPreco("500.00", saldoCaixa(idBruno));
            assertPreco("0.00", saldoReservado(idBruno));

            var carteiraAlheia = new java.util.HashMap<String, Object>(pedido(ativo.getId(), "VENDA", 5, "50.00"));
            carteiraAlheia.put("usuario", Map.of("id", idBruno));
            assertEquals(400, enviar(ana, "POST", "/ordens", carteiraAlheia).statusCode());
            var vendaSemAcoes = enviar(ana, "POST", "/ordens", pedido(ativo.getId(), "VENDA", 5, "50.00"));
            assertEquals(409, vendaSemAcoes.statusCode());
            assertEquals(10, quantidade(idBruno, ativo.getId()));
            assertEquals(5, reservadas(idBruno, ativo.getId()));

            var cancelamento = enviar(ana, "DELETE", "/ordens/" + ordemBruno, null);
            assertEquals(404, cancelamento.statusCode());
            assertEquals(404, enviar(ana, "GET", "/ordens/" + ordemBruno + "/rastreamento", null).statusCode());
            assertEquals("PENDENTE", jdbc.queryForObject("select status from ordem where id = ?", String.class, ordemBruno));
            assertEquals(5, reservadas(idBruno, ativo.getId()));
            var negado = auditoria(saida).stream()
                    .filter(linha -> "ACESSO_NEGADO".equals(linha.get("evento").asString()))
                    .filter(linha -> linha.get("recursoId").asLong() == ordemBruno)
                    .toList();
            assertEquals(List.of("cancelar", "rastrear"), negado.stream().map(linha -> linha.get("operacao").asString()).toList());
            assertEquals(idAna, negado.getFirst().get("usuarioId").asLong());
            assertEquals(idBruno, negado.getFirst().get("donoId").asLong());

            var compra = enviar(ana, "POST", "/ordens", pedido(ativo.getId(), "COMPRA", 2, "50.00"));
            assertEquals(201, compra.statusCode(), compra.body());
            assertEquals("EXECUTADA", ana.dados(compra).get("status").asString());
            assertPreco("900.00", saldoCaixa(idAna));
            assertPreco("600.00", saldoCaixa(idBruno));
            assertEquals(2, quantidade(idAna, ativo.getId()));
            assertEquals(8, quantidade(idBruno, ativo.getId()));

            var ordensAna = ana.dados(enviar(ana, "GET", "/ordens", null));
            assertTrue(ordensAna.valueStream().allMatch(ordem -> ordem.get("investidor").asLong() == idAna));
            assertTrue(ordensAna.valueStream().noneMatch(ordem -> ordem.get("id").asLong() == ordemBruno));
            var negociosAna = ana.dados(enviar(ana, "GET", "/mercado/investidores/me/negociacoes", null));
            assertEquals(1, negociosAna.size());
            assertEquals("COMPRA", negociosAna.get(0).get("lado").asString());
            var recuperacao = ana.dados(enviar(ana, "GET", "/api/conexoes/recuperacao", null));
            assertEquals(idAna, recuperacao.get("investidor").asLong());
            assertEquals(1, recuperacao.get("carteira").size());

            var cancelamentoLegitimo = enviar(bruno, "DELETE", "/ordens/" + ordemBruno, null);
            assertEquals(200, cancelamentoLegitimo.statusCode(), cancelamentoLegitimo.body());
            assertEquals(0, reservadas(idBruno, ativo.getId()));
            Thread.sleep(300);
            assertTrue(mensagensAna.stream().noneMatch(m -> m.contains("ORDEM_ATUALIZADA") && m.contains("\"ordemId\":" + ordemBruno)),
                    mensagensAna.toString());
            assertTrue(mensagensAna.stream().anyMatch(m -> m.contains("ORDEM_ATUALIZADA")), "Ana deve receber a própria ordem");
            socketAna.abort();

            var monitor = ana.dados(enviar(ana, "GET", "/api/monitoramento", null)).get("seguranca");
            assertTrue(monitor.get("acessosNegados").asLong() >= 2, monitor.toString());
            assertTrue(monitor.get("camposNaoPermitidos").asLong() >= 3, monitor.toString());
        }
    }

    @Test
    void requisicoesSemSessaoOuSemCsrfSaoRejeitadas(CapturedOutput saida) throws Exception {
        try (var anonimo = new HttpTestUtil(port); var cliente = new HttpTestUtil(port)) {
            assertEquals(401, anonimo.enviar("GET", "/mercado/investidores/me/saldo", null, null).statusCode());
            assertEquals(401, anonimo.enviar("GET", "/ordens", null, null).statusCode());
            assertThrows(Exception.class, () -> anonimo.conectarWebSocket("/ws/mercado", new WebSocket.Listener() {}));

            long id = entrar(cliente, novoEmail());
            var semCsrf = cliente.enviar("POST", "/ordens", pedido(1L, "COMPRA", 1, "10.00"), null);
            assertEquals(403, semCsrf.statusCode());
            assertTrue(auditoria(saida).stream().anyMatch(linha -> "CSRF_INVALIDO".equals(linha.get("evento").asString())
                    && linha.get("usuarioId").asLong() == id));
            assertEquals(403, cliente.enviar("DELETE", "/ordens/1", null, null).statusCode());
        }
    }

    @Test
    void loginEBloqueadoAposTentativasSeguidasComSenhaErrada(CapturedOutput saida) throws Exception {
        var email = novoEmail();
        try (var atacante = new HttpTestUtil(port); var dono = new HttpTestUtil(port); var outro = new HttpTestUtil(port)) {
            assertEquals(201, enviar(atacante, "POST", "/api/auth/cadastro",
                    Map.of("nome", "Investidor Teste", "email", email, "senha", SENHA)).statusCode());
            for (int i = 0; i < 5; i++) {
                assertEquals(401, enviar(atacante, "POST", "/api/auth/login",
                        Map.of("email", email.toUpperCase(), "senha", "Errada" + i + "!x")).statusCode());
            }
            var bloqueado = enviar(dono, "POST", "/api/auth/login", Map.of("email", email, "senha", SENHA));
            assertEquals(429, bloqueado.statusCode());
            assertTrue(bloqueado.headers().firstValue("Retry-After").isPresent());
            assertTrue(bloqueado.body().contains("Tente novamente"), bloqueado.body());

            entrar(outro, novoEmail());

            var eventos = auditoria(saida).stream()
                    .filter(linha -> email.equals(linha.get("email") == null ? null : linha.get("email").asString()))
                    .map(linha -> linha.get("evento").asString())
                    .toList();
            assertEquals(List.of("LOGIN_RECUSADO", "LOGIN_RECUSADO", "LOGIN_RECUSADO", "LOGIN_RECUSADO",
                    "LOGIN_BLOQUEADO", "LOGIN_BLOQUEADO"), eventos);
            assertTrue(saida.getOut().lines().noneMatch(linha -> linha.contains(SENHA)), "A senha não pode aparecer nos logs");

            Thread.sleep(2_100);
            var liberado = enviar(dono, "POST", "/api/auth/login", Map.of("email", email, "senha", SENHA));
            assertEquals(200, liberado.statusCode(), liberado.body());
        }
    }

    @Test
    void identificadorDaSessaoNaoExpoeOCookie() throws Exception {
        try (var cliente = new HttpTestUtil(port)) {
            var email = novoEmail();
            assertEquals(201, enviar(cliente, "POST", "/api/auth/cadastro",
                    Map.of("nome", "Investidor Teste", "email", email, "senha", SENHA)).statusCode());
            var login = cliente.dados(enviar(cliente, "POST", "/api/auth/login", Map.of("email", email, "senha", SENHA)));
            var cookie = cliente.cookies().getCookieStore().get(URI.create("http://localhost:" + port)).stream()
                    .filter(c -> c.getName().equals("SESSION")).findFirst().orElseThrow();
            var idReal = new String(Base64.getDecoder().decode(cookie.getValue()));
            var identificador = login.get("idSessao").asString();
            assertTrue(identificador.matches("[0-9a-f]{16}"), identificador);
            assertFalse(idReal.contains(identificador));
            assertFalse(cookie.getValue().contains(identificador));
            assertTrue(cookie.isHttpOnly());

            var atual = cliente.dados(enviar(cliente, "GET", "/api/sessoes/atual", null));
            assertEquals(identificador, atual.get("idSessao").asString());
        }
    }

    private List<JsonNode> auditoria(CapturedOutput saida) {
        return saida.getOut().lines()
                .filter(linha -> linha.startsWith("{") && linha.contains("\"" + AuditoriaSeguranca.LOGGER + "\""))
                .map(JSON::readTree)
                .filter(linha -> AuditoriaSeguranca.LOGGER.equals(linha.get("logger_name").asString()))
                .toList();
    }

    private BigDecimal saldoCaixa(long id) {
        return jdbc.queryForObject("select saldo_caixa from usuario where id = ?", BigDecimal.class, id);
    }

    private BigDecimal saldoReservado(long id) {
        return jdbc.queryForObject("select saldo_reservado from usuario where id = ?", BigDecimal.class, id);
    }

    private int quantidade(long usuario, long ativo) {
        return jdbc.queryForObject("select coalesce(sum(quantidade), 0) from posicao where usuario_id = ? and ativo_id = ?",
                Integer.class, usuario, ativo);
    }

    private int reservadas(long usuario, long ativo) {
        return jdbc.queryForObject("select coalesce(sum(quantidade_reservada), 0) from posicao where usuario_id = ? and ativo_id = ?",
                Integer.class, usuario, ativo);
    }

    private void assertPreco(String esperado, BigDecimal valor) {
        assertEquals(0, new BigDecimal(esperado).compareTo(valor), () -> esperado + " != " + valor);
    }

    private static String novoEmail() {
        return UUID.randomUUID() + "@example.test";
    }

    private long entrar(HttpTestUtil cliente, String email) throws Exception {
        assertEquals(201, enviar(cliente, "POST", "/api/auth/cadastro",
                Map.of("nome", "Investidor Teste", "email", email, "senha", SENHA)).statusCode());
        var login = enviar(cliente, "POST", "/api/auth/login", Map.of("email", email, "senha", SENHA));
        assertEquals(200, login.statusCode(), login.body());
        return cliente.dados(login).get("usuario").get("id").asLong();
    }

    private Map<String, Object> pedido(Long ativo, String tipo, int quantidade, String preco) {
        return Map.of("ativo", ativo, "tipo", tipo, "quantidade", quantidade, "preco", preco);
    }

    private HttpResponse<String> enviar(HttpTestUtil cliente, String metodo, String rota, Object corpo) throws Exception {
        var csrf = cliente.dados(cliente.enviar("GET", "/api/auth/csrf", null, null));
        return cliente.enviar(metodo, rota, corpo, csrf);
    }
}
