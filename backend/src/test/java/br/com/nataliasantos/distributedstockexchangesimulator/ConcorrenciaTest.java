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
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.datasource.url=jdbc:h2:mem:concorrencia;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa", "spring.datasource.password="
})
class ConcorrenciaTest {
    private static final Path RELATORIO = Path.of("target", "relatorios", "concorrencia.md");

    @LocalServerPort int port;
    @Autowired AtivoRepository ativos;
    @Autowired JdbcTemplate jdbc;

    private final Map<String, String> relatorio = new ConcurrentHashMap<>();

    @Test
    void ordensConflitantesDeVariosInvestidoresPreservamSaldoECarteira() throws Exception {
        var ativo = ativos.save(new Ativo("CCR3", "Ativo concorrente", new BigDecimal("50.00"), 1000)).getId();
        var compradores = new ArrayList<Participante>();
        var vendedores = new ArrayList<Participante>();
        try {
            for (int i = 0; i < 10; i++) {
                var comprador = participante("600.00", ativo, 0);
                var vendedor = participante("0.00", ativo, 10);
                compradores.add(comprador);
                vendedores.add(vendedor);
            }
            var todos = new ArrayList<Participante>(compradores);
            todos.addAll(vendedores);
            var antes = retrato(todos, ativo);

            var tarefas = new ArrayList<Callable<Integer>>();
            for (var vendedor : vendedores) {
                tarefas.add(() -> vendedor.ordem(ativo, "VENDA", 10, "50.00"));
            }
            for (var comprador : compradores) {
                tarefas.add(() -> comprador.ordem(ativo, "COMPRA", 8, "50.00"));
                tarefas.add(() -> comprador.ordem(ativo, "COMPRA", 8, "50.00"));
            }
            var status = executarJuntos(tarefas);

            long aceitas = status.stream().filter(s -> s == 201).count();
            long recusadas = status.stream().filter(s -> s == 409).count();
            assertEquals(status.size(), aceitas + recusadas, status.toString());
            assertEquals(20, aceitas, "Cada comprador só tem saldo para uma ordem de 8 x R$ 50,00");
            assertEquals(10, recusadas);

            var depois = retrato(todos, ativo);
            verificarConsistencia(ativo, todos);
            assertEquals(antes.caixa(), depois.caixa(), "O dinheiro total não pode mudar com as negociações");
            assertEquals(antes.acoes(), depois.acoes(), "A quantidade total de ações não pode mudar");
            int negociadas = jdbc.queryForObject("""
                    select coalesce(sum(n.quantidade), 0) from negociacao n join ordem o on o.id = n.ordem_compra_id
                    where o.ativo_id = ?
                    """, Integer.class, ativo);
            assertEquals(80, negociadas, "Os 10 compradores aceitos compram 8 ações cada");

            registrar("Ordens conflitantes entre 20 investidores", status.size(), aceitas, recusadas, antes, depois);
        } finally {
            fechar(compradores);
            fechar(vendedores);
        }
    }

    @Test
    void mesmoInvestidorEnviandoOrdensSimultaneasNaoUltrapassaOSaldo() throws Exception {
        var ativo = ativos.save(new Ativo("CMS3", "Ativo do mesmo investidor", new BigDecimal("20.00"), 1000)).getId();
        var investidor = participante("100.00", ativo, 12);
        try {
            var antes = retrato(List.of(investidor), ativo);
            var tarefas = new ArrayList<Callable<Integer>>();
            for (int i = 0; i < 10; i++) {
                tarefas.add(() -> investidor.ordem(ativo, "COMPRA", 1, "30.00"));
                tarefas.add(() -> investidor.ordem(ativo, "VENDA", 4, "40.00"));
            }
            var status = executarJuntos(tarefas);

            long aceitas = status.stream().filter(s -> s == 201).count();
            assertEquals(6, aceitas, "Saldo para 3 compras de R$ 30,00 e ações para 3 vendas de 4");
            assertEquals(14, status.stream().filter(s -> s == 409).count());
            verificarConsistencia(ativo, List.of(investidor));
            assertEquals(new BigDecimal("90.00"), jdbc.queryForObject(
                    "select saldo_reservado from usuario where id = ?", BigDecimal.class, investidor.id));
            assertEquals(12, jdbc.queryForObject(
                    "select quantidade_reservada from posicao where usuario_id = ? and ativo_id = ?",
                    Integer.class, investidor.id, ativo));
            registrar("Mesmo investidor com 20 ordens simultâneas", status.size(), aceitas, status.size() - aceitas,
                    antes, retrato(List.of(investidor), ativo));
        } finally {
            investidor.cliente.close();
        }
    }

    @Test
    void cancelamentoEExecucaoSimultaneosNaoLiberamNemConsomemDuasVezes() throws Exception {
        var ativo = ativos.save(new Ativo("CCX3", "Ativo cancelamento", new BigDecimal("10.00"), 1000)).getId();
        var comprador = participante("1000.00", ativo, 0);
        var vendedor = participante("0.00", ativo, 100);
        try {
            var antes = retrato(List.of(comprador, vendedor), ativo);
            int executadas = 0;
            int canceladas = 0;
            for (int rodada = 0; rodada < 15; rodada++) {
                var ordem = comprador.registrar(ativo, "COMPRA", 5, "10.00");
                var status = executarJuntos(List.of(
                        () -> comprador.cancelar(ordem),
                        () -> vendedor.ordem(ativo, "VENDA", 5, "10.00")));
                var situacao = jdbc.queryForObject("select status from ordem where id = ?", String.class, ordem);
                if ("EXECUTADA".equals(situacao)) {
                    executadas++;
                    assertEquals(409, status.get(0));
                } else {
                    canceladas++;
                    assertEquals("CANCELADA", situacao);
                    assertEquals(200, status.get(0));
                    var sobra = jdbc.queryForObject("""
                            select id from ordem where usuario_id = ? and status = 'PENDENTE' and tipo = 'VENDA'
                            """, Long.class, vendedor.id);
                    assertEquals(200, vendedor.cancelar(sobra));
                }
                verificarConsistencia(ativo, List.of(comprador, vendedor));
            }
            var depois = retrato(List.of(comprador, vendedor), ativo);
            assertEquals(antes.caixa(), depois.caixa());
            assertEquals(antes.acoes(), depois.acoes());
            assertEquals(15, executadas + canceladas);
            registrar("Cancelamento x execução da mesma ordem (15 rodadas)", 30, executadas, canceladas, antes, depois);
        } finally {
            comprador.cliente.close();
            vendedor.cliente.close();
        }
    }

    private void verificarConsistencia(long ativo, List<Participante> participantes) {
        for (var participante : participantes) {
            var reservadoEsperado = jdbc.queryForObject("""
                    select coalesce(sum(preco_limite * quantidade_restante), 0) from ordem
                    where usuario_id = ? and tipo = 'COMPRA' and status = 'PENDENTE' and reserva_ativa
                    """, BigDecimal.class, participante.id);
            var saldo = jdbc.queryForMap("select saldo_caixa, saldo_reservado from usuario where id = ?", participante.id);
            var caixa = (BigDecimal) saldo.get("saldo_caixa");
            var reservado = (BigDecimal) saldo.get("saldo_reservado");
            assertEquals(0, reservadoEsperado.compareTo(reservado), "Reserva de saldo divergente: investidor " + participante.id);
            assertTrue(caixa.compareTo(reservado) >= 0 && reservado.signum() >= 0, "Saldo negativo: investidor " + participante.id);

            var acoesReservadas = jdbc.queryForObject("""
                    select coalesce(sum(quantidade_restante), 0) from ordem
                    where usuario_id = ? and ativo_id = ? and tipo = 'VENDA' and status = 'PENDENTE' and reserva_ativa
                    """, Integer.class, participante.id, ativo);
            var posicao = jdbc.queryForList("""
                    select quantidade, quantidade_reservada from posicao where usuario_id = ? and ativo_id = ?
                    """, participante.id, ativo);
            int reservadas = posicao.isEmpty() ? 0 : ((Number) posicao.getFirst().get("quantidade_reservada")).intValue();
            int quantidade = posicao.isEmpty() ? 0 : ((Number) posicao.getFirst().get("quantidade")).intValue();
            assertEquals(acoesReservadas, reservadas, "Reserva de ações divergente: investidor " + participante.id);
            assertTrue(quantidade >= reservadas && reservadas >= 0, "Carteira negativa: investidor " + participante.id);
        }
    }

    private Retrato retrato(List<Participante> participantes, long ativo) {
        var ids = participantes.stream().map(p -> String.valueOf(p.id)).collect(Collectors.joining(","));
        var caixa = jdbc.queryForObject("select coalesce(sum(saldo_caixa), 0) from usuario where id in (" + ids + ")",
                BigDecimal.class);
        var reservado = jdbc.queryForObject("select coalesce(sum(saldo_reservado), 0) from usuario where id in (" + ids + ")",
                BigDecimal.class);
        var acoes = jdbc.queryForObject("select coalesce(sum(quantidade), 0) from posicao where ativo_id = ?",
                Integer.class, ativo);
        return new Retrato(caixa.stripTrailingZeros(), reservado.stripTrailingZeros(), acoes);
    }

    private void registrar(String cenario, int ordens, long aceitas, long recusadas, Retrato antes, Retrato depois)
            throws Exception {
        relatorio.put(cenario, "| %s | %d | %d | %d | %s → %s | %d → %d | OK |".formatted(cenario, ordens, aceitas,
                recusadas, antes.caixa().toPlainString(), depois.caixa().toPlainString(), antes.acoes(), depois.acoes()));
        Files.createDirectories(RELATORIO.getParent());
        var linhas = new ArrayList<String>();
        if (Files.exists(RELATORIO)) {
            linhas.addAll(Files.readAllLines(RELATORIO).stream().filter(l -> !l.startsWith("| " + cenario + " |")).toList());
        } else {
            linhas.add("| Cenário | Requisições | Aceitas / executadas | Recusadas / canceladas | Caixa total (antes → depois) | Ações (antes → depois) | Consistência |");
            linhas.add("| --- | --- | --- | --- | --- | --- | --- |");
        }
        linhas.add(relatorio.get(cenario));
        Files.write(RELATORIO, linhas);
    }

    private List<Integer> executarJuntos(List<Callable<Integer>> tarefas) throws Exception {
        try (var executor = Executors.newFixedThreadPool(tarefas.size())) {
            var largada = new CountDownLatch(tarefas.size());
            var futuros = new ArrayList<Future<Integer>>();
            for (var tarefa : tarefas) {
                futuros.add(executor.submit(() -> {
                    largada.countDown();
                    largada.await(10, TimeUnit.SECONDS);
                    return tarefa.call();
                }));
            }
            var status = new ArrayList<Integer>();
            for (var futuro : futuros) status.add(futuro.get(30, TimeUnit.SECONDS));
            return status;
        }
    }

    private Participante participante(String saldo, long ativo, int acoes) throws Exception {
        var cliente = new HttpTestUtil(port);
        var email = UUID.randomUUID() + "@concorrencia.test";
        var token = csrf(cliente);
        assertEquals(201, cliente.enviar("POST", "/api/auth/cadastro",
                Map.of("nome", "Participante", "email", email, "senha", "Senha123!"), token).statusCode());
        var login = cliente.enviar("POST", "/api/auth/login", Map.of("email", email, "senha", "Senha123!"), csrf(cliente));
        long id = cliente.dados(login).get("usuario").get("id").asLong();
        jdbc.update("update usuario set saldo_caixa = ? where id = ?", new BigDecimal(saldo), id);
        if (acoes > 0) {
            jdbc.update("insert into posicao (usuario_id, ativo_id, quantidade) values (?, ?, ?)", id, ativo, acoes);
        }
        return new Participante(id, cliente, csrf(cliente));
    }

    private JsonNode csrf(HttpTestUtil cliente) throws Exception {
        return cliente.dados(cliente.enviar("GET", "/api/auth/csrf", null, null));
    }

    private void fechar(List<Participante> participantes) {
        participantes.forEach(p -> p.cliente.close());
    }

    private record Retrato(BigDecimal caixa, BigDecimal reservado, int acoes) {}

    private record Participante(long id, HttpTestUtil cliente, JsonNode token) {
        int ordem(long ativo, String tipo, int quantidade, String preco) throws Exception {
            return cliente.enviar("POST", "/ordens", Map.of("ativo", ativo, "tipo", tipo, "quantidade", quantidade,
                    "preco", preco), token).statusCode();
        }

        long registrar(long ativo, String tipo, int quantidade, String preco) throws Exception {
            var resposta = cliente.enviar("POST", "/ordens", Map.of("ativo", ativo, "tipo", tipo,
                    "quantidade", quantidade, "preco", preco), token);
            assertEquals(201, resposta.statusCode(), resposta.body());
            return cliente.dados(resposta).get("id").asLong();
        }

        int cancelar(long ordem) throws Exception {
            return cliente.enviar("DELETE", "/ordens/" + ordem, null, token).statusCode();
        }
    }
}
