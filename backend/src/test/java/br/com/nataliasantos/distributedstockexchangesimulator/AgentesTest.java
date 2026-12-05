package br.com.nataliasantos.distributedstockexchangesimulator;

import br.com.nataliasantos.distributedstockexchangesimulator.core.enums.PerfilAgente;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.ativo.Ativo;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.repository.agente.AgenteRepository;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.repository.ativo.AtivoRepository;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.agentes.AgentesService;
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
import java.util.Map;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.datasource.url=jdbc:h2:mem:agentes;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa", "spring.datasource.password=",
        "simulacao.agentes.intervalo.conservador=1h", "simulacao.agentes.intervalo.agressivo=1h"
})
class AgentesTest {
    @LocalServerPort int port;
    @Autowired AgentesService service;
    @Autowired AgenteRepository agentes;
    @Autowired AtivoRepository ativos;
    @Autowired JdbcTemplate jdbc;

    @Test
    void agentesOperamComEstrategiasDiferentesEReagemAoEventoEconomico() throws Exception {
        try (var cliente = new HttpTestUtil(port)) {
            entrar(cliente, "observador.agentes@example.test");
            long ativo = ativos.save(new Ativo("AGT3", "Ativo dos agentes", new BigDecimal("50.00"), 1000)).getId();
            long conservador = agentes.findByPerfil(PerfilAgente.CONSERVADOR).orElseThrow().getId();
            long agressivo = agentes.findByPerfil(PerfilAgente.AGRESSIVO).orElseThrow().getId();

            var lista = cliente.dados(cliente.enviar("GET", "/api/simulacao/agentes", null, null));
            assertEquals(2, lista.size());
            assertEquals("CONSERVADOR", lista.get(0).get("perfil").asString());
            assertEquals("AGRESSIVO", lista.get(1).get("perfil").asString());
            assertFalse(lista.get(0).get("executando").asBoolean());
            assertNotEquals(lista.get(0).get("estrategia").asString(), lista.get(1).get("estrategia").asString());
            assertEquals(2, jdbc.queryForObject("select count(*) from usuario where tipo = 'AGENTE'", Integer.class));

            assertEquals(200, enviar(cliente, "POST", "/api/simulacao/agentes/" + conservador + "/iniciar", null).statusCode());
            assertEquals(200, enviar(cliente, "POST", "/api/simulacao/agentes/" + agressivo + "/iniciar", null).statusCode());
            assertEquals(200, quantidadeDoAgente(conservador, ativo));
            assertEquals(200, quantidadeDoAgente(agressivo, ativo));

            service.executarRodada(conservador);
            var livro = cliente.dados(cliente.enviar("GET", "/api/ativos/" + ativo + "/livro-ofertas", null, null));
            assertPreco("49.50", livro.get("compras").get(0).get("preco").decimalValue());
            assertPreco("50.50", livro.get("vendas").get(0).get("preco").decimalValue());
            assertEquals("AGENTE", jdbc.queryForObject("""
                    select u.tipo from ordem o join usuario u on u.id = o.usuario_id where o.id = ?
                    """, String.class, livro.get("compras").get(0).get("id").asLong()));
            var atividades = cliente.dados(cliente.enviar("GET", "/api/simulacao/atividades?agente=" + conservador, null, null));
            assertEquals(2, atividades.size());
            assertEquals("Agente Conservador", atividades.get(0).get("nomeAgente").asString());
            assertEquals("PENDENTE", atividades.get(0).get("resultado").asString());
            assertTrue(atividades.get(0).get("ordem").asLong() > 0);

            service.executarRodada(agressivo);
            assertEquals(0, contarAtividades(agressivo));
            assertEquals(new BigDecimal("50.00"), precoAtual(ativo));

            var eventos = new Eventos();
            var socket = cliente.conectarWebSocket("/ws/mercado", eventos);
            try {
                var disparo = enviar(cliente, "POST", "/api/simulacao/eventos",
                        Map.of("ativo", ativo, "variacaoPercentual", 20, "descricao", "Crise no setor de teste"));
                assertEquals(201, disparo.statusCode(), disparo.body());
                var evento = cliente.dados(disparo);
                assertPreco("50.00", evento.get("precoReferenciaAnterior").decimalValue());
                assertPreco("40.00", evento.get("precoReferencia").decimalValue());
                var mensagem = eventos.proximo("EVENTO_ECONOMICO");
                assertEquals("Crise no setor de teste", mensagem.get("descricao").asString());
                assertEquals(ativo, mensagem.get("ativoId").asLong());
            } finally {
                socket.abort();
            }
            var referencias = cliente.dados(cliente.enviar("GET", "/api/simulacao/referencias", null, null));
            assertPreco("40.00", referencias.get(0).get("precoReferencia").decimalValue());
            assertEquals(1, cliente.dados(cliente.enviar("GET", "/api/simulacao/eventos", null, null)).size());

            service.executarRodada(agressivo);
            var resultadoVenda = jdbc.queryForObject("""
                    select resultado from atividade_agente where agente_id = ? and acao = 'VENDA' order by id limit 1
                    """, String.class, agressivo);
            assertTrue(java.util.Set.of("EXECUTADA", "PARCIAL").contains(resultadoVenda), resultadoVenda);
            assertEquals(new BigDecimal("49.50"), precoAtual(ativo));

            service.executarRodada(conservador);
            assertTrue(jdbc.queryForObject("""
                    select count(*) from atividade_agente where agente_id = ? and acao = 'CANCELAMENTO'
                    """, Integer.class, conservador) >= 1);
            var compraConservador = jdbc.queryForObject("""
                    select max(o.preco_limite) from ordem o join agente a on a.usuario_id = o.usuario_id
                    where a.id = ? and o.status = 'PENDENTE' and o.tipo = 'COMPRA'
                    """, BigDecimal.class, conservador);
            assertTrue(compraConservador.compareTo(new BigDecimal("45.00")) < 0, compraConservador::toPlainString);

            service.executarRodada(agressivo);
            assertTrue(precoAtual(ativo).compareTo(new BigDecimal("45.00")) < 0, () -> precoAtual(ativo).toPlainString());

            assertEquals(200, enviar(cliente, "POST", "/api/simulacao/agentes/" + agressivo + "/parar", null).statusCode());
            long antes = contarAtividades(agressivo);
            service.executarRodada(agressivo);
            assertEquals(antes, contarAtividades(agressivo));
            assertEquals(404, enviar(cliente, "POST", "/api/simulacao/agentes/999/iniciar", null).statusCode());
            assertEquals(400, enviar(cliente, "POST", "/api/simulacao/eventos",
                    Map.of("ativo", ativo, "variacaoPercentual", 80)).statusCode());
        }
    }

    @Test
    void simulacaoExigeAutenticacao() throws Exception {
        try (var cliente = new HttpTestUtil(port)) {
            assertEquals(401, cliente.enviar("GET", "/api/simulacao/agentes", null, null).statusCode());
        }
    }

    private void assertPreco(String esperado, BigDecimal valor) {
        assertEquals(0, new BigDecimal(esperado).compareTo(valor), () -> esperado + " != " + valor);
    }

    private int quantidadeDoAgente(long agente, long ativo) {
        return jdbc.queryForObject("""
                select p.quantidade from posicao p join agente a on a.usuario_id = p.usuario_id
                where a.id = ? and p.ativo_id = ?
                """, Integer.class, agente, ativo);
    }

    private long contarAtividades(long agente) {
        return jdbc.queryForObject("select count(*) from atividade_agente where agente_id = ?", Long.class, agente);
    }

    private BigDecimal precoAtual(long ativo) {
        return jdbc.queryForObject("select preco_atual from ativo where id = ?", BigDecimal.class, ativo);
    }

    private void entrar(HttpTestUtil cliente, String email) throws Exception {
        assertEquals(201, enviar(cliente, "POST", "/api/auth/cadastro",
                Map.of("nome", "Observador", "email", email, "senha", "Senha123!")).statusCode());
        assertEquals(200, enviar(cliente, "POST", "/api/auth/login",
                Map.of("email", email, "senha", "Senha123!")).statusCode());
    }

    private HttpResponse<String> enviar(HttpTestUtil cliente, String metodo, String rota, Object corpo) throws Exception {
        var csrf = cliente.enviar("GET", "/api/auth/csrf", null, null);
        return cliente.enviar(metodo, rota, corpo, cliente.dados(csrf));
    }

    private static class Eventos implements WebSocket.Listener {
        private final LinkedBlockingQueue<JsonNode> fila = new LinkedBlockingQueue<>();
        private final StringBuilder texto = new StringBuilder();

        @Override
        public CompletionStage<?> onText(WebSocket websocket, CharSequence parte, boolean ultima) {
            texto.append(parte);
            if (ultima) {
                fila.add(new JsonMapper().readTree(texto.toString()));
                texto.setLength(0);
            }
            websocket.request(1);
            return null;
        }

        JsonNode proximo(String tipo) throws InterruptedException {
            long limite = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (System.nanoTime() < limite) {
                var evento = fila.poll(200, TimeUnit.MILLISECONDS);
                if (evento != null && tipo.equals(evento.get("tipo").asString())) return evento;
            }
            return fail("Mensagem " + tipo + " não recebida");
        }
    }
}
