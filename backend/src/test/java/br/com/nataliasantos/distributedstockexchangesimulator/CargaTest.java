package br.com.nataliasantos.distributedstockexchangesimulator;

import br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.ativo.Ativo;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.repository.agente.AgenteRepository;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.repository.ativo.AtivoRepository;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.agentes.AgentesService;
import br.com.nataliasantos.distributedstockexchangesimulator.utils.HttpTestUtil;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.net.http.WebSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.datasource.url=${carga.db.url:jdbc:h2:mem:carga;MODE=PostgreSQL;DB_CLOSE_DELAY=-1}",
        "spring.datasource.username=${carga.db.usuario:sa}",
        "spring.datasource.password=${carga.db.senha:}",
        "simulacao.agentes.intervalo.conservador=500ms",
        "simulacao.agentes.intervalo.agressivo=250ms"
})
class CargaTest {
    private static final Path RELATORIO = Path.of("target", "relatorios", "teste-carga.md");
    private static final int ITERACOES = 15;

    @LocalServerPort int port;
    @Autowired AtivoRepository ativos;
    @Autowired AgenteRepository agentes;
    @Autowired AgentesService agentesService;
    @Autowired JdbcTemplate jdbc;
    @Value("${spring.datasource.url}") String banco;
    @Value("${carga.participantes:5,20}") int[] niveis;
    @Value("${carga.limite-nominal:50}") int limiteNominal;
    @Value("${carga.p95-maximo-ms:2000}") long p95Maximo;

    @Test
    void sistemaSuportaParticipantesSimultaneosSemInconsistencias() throws Exception {
        long ativo = ativos.save(new Ativo("CG%03d".formatted(System.currentTimeMillis() % 1000), "Ativo de carga",
                new BigDecimal("50.00"), 100_000)).getId();
        agentes.findAll().forEach(agente -> agentesService.iniciar(agente.getId()));
        try {
            var resultados = new ArrayList<Resultado>();
            for (int participantes : niveis) {
                var clientes = new ArrayList<Investidor>();
                for (int i = 0; i < participantes; i++) clientes.add(criarInvestidor(ativo));
                var antes = totais(ativo);
                var resultado = executar(clientes, ativo);
                resultados.add(resultado);
                agentes.findAll().forEach(agente -> agentesService.parar(agente.getId()));
                Thread.sleep(600);
                verificarConsistencia(ativo, antes);
                agentes.findAll().forEach(agente -> agentesService.iniciar(agente.getId()));
            }
            gravarRelatorio(resultados);
            for (var resultado : resultados) {
                assertEquals(0, resultado.erros(),
                        () -> "Erros na carga com " + resultado.participantes() + ": " + resultado.amostraErros());
                if (resultado.participantes() <= limiteNominal) {
                    assertTrue(resultado.percentil(95) < p95Maximo,
                            "p95 acima de " + p95Maximo + " ms com " + resultado.participantes() + " participantes");
                }
            }
        } finally {
            agentes.findAll().forEach(agente -> agentesService.parar(agente.getId()));
        }
    }

    private Resultado executar(List<Investidor> clientes, long ativo) throws Exception {
        int participantes = clientes.size();
        var tempos = new ConcurrentHashMap<String, List<Long>>();
        var erros = Collections.synchronizedList(new ArrayList<String>());
        var recusadas = new AtomicInteger();
        var mensagens = new AtomicInteger();
        var execucoes = Collections.synchronizedList(new ArrayList<Long>());
        long negociacoesAntes = contarNegociacoes(ativo);
        var sockets = new ArrayList<WebSocket>();
        for (var cliente : clientes) {
            sockets.add(cliente.http.conectarWebSocket("/ws/mercado", new WebSocket.Listener() {
                @Override
                public CompletionStage<?> onText(WebSocket websocket, CharSequence dados, boolean ultima) {
                    if (ultima) mensagens.incrementAndGet();
                    websocket.request(1);
                    return null;
                }
            }));
        }

        long inicio;
        long fim;
        var monitor = new MonitorRecursos();
        try (var executor = Executors.newFixedThreadPool(participantes)) {
            var largada = new CountDownLatch(participantes);
            var futuros = new ArrayList<Future<?>>();
            for (var cliente : clientes) {
                futuros.add(executor.submit(() -> {
                    largada.countDown();
                    largada.await(10, TimeUnit.SECONDS);
                    operar(cliente, ativo, tempos, erros, recusadas, execucoes);
                    return null;
                }));
            }
            inicio = System.nanoTime();
            monitor.iniciar();
            for (var futuro : futuros) futuro.get(10, TimeUnit.MINUTES);
            fim = System.nanoTime();
        } finally {
            monitor.parar();
            sockets.forEach(WebSocket::abort);
            clientes.forEach(cliente -> cliente.http.close());
        }

        var todos = new ArrayList<Long>();
        tempos.values().forEach(todos::addAll);
        Collections.sort(todos);
        var porOperacao = new LinkedHashMap<String, List<Long>>();
        for (var operacao : List.of("Enviar ordem", "Cancelar ordem", "Consultar livro", "Consultar saldo")) {
            var lista = new ArrayList<>(tempos.getOrDefault(operacao, List.of()));
            Collections.sort(lista);
            porOperacao.put(operacao, lista);
        }
        var tempoExecucoes = new ArrayList<>(execucoes);
        Collections.sort(tempoExecucoes);
        return new Resultado(participantes, todos, porOperacao, (fim - inicio) / 1_000_000, erros.size(),
                List.copyOf(erros.subList(0, Math.min(3, erros.size()))), recusadas.get(), mensagens.get(),
                tempoExecucoes, contarNegociacoes(ativo) - negociacoesAntes, monitor.cpuMedia(), monitor.cpuMaxima(),
                monitor.memoriaMaximaMb());
    }

    private long contarNegociacoes(long ativo) {
        return jdbc.queryForObject("""
                select count(*) from negociacao n join ordem o on o.id = n.ordem_compra_id where o.ativo_id = ?
                """, Long.class, ativo);
    }

    private void operar(Investidor investidor, long ativo, Map<String, List<Long>> tempos, List<String> erros,
                        AtomicInteger recusadas, List<Long> execucoes) throws Exception {
        var aleatorio = new Random(investidor.id);
        for (int i = 0; i < ITERACOES; i++) {
            var tipo = (i + investidor.id) % 2 == 0 ? "COMPRA" : "VENDA";
            var preco = new BigDecimal(4950 + aleatorio.nextInt(101)).movePointLeft(2);
            var corpo = Map.of("ativo", ativo, "tipo", tipo, "quantidade", 1 + aleatorio.nextInt(5), "preco", preco);
            var envio = medir(tempos, "Enviar ordem", () -> investidor.http.enviar("POST", "/ordens", corpo, investidor.csrf));
            if (envio.status() == 409) {
                recusadas.incrementAndGet();
            } else if (envio.status() != 201) {
                erros.add("POST /ordens -> " + envio.status());
            } else {
                var ordem = investidor.http.dados(envio.resposta());
                if (ordem.get("quantidadeRestante").asInt() < ordem.get("quantidade").asInt()) {
                    execucoes.add(envio.duracao());
                }
                if (i % 3 == 2 && "PENDENTE".equals(ordem.get("status").asString())) {
                    var cancelamento = medir(tempos, "Cancelar ordem", () ->
                            investidor.http.enviar("DELETE", "/ordens/" + ordem.get("id").asLong(), null, investidor.csrf));
                    if (cancelamento.status() == 409) recusadas.incrementAndGet();
                    else if (cancelamento.status() != 200) erros.add("DELETE /ordens -> " + cancelamento.status());
                }
            }
            var livro = medir(tempos, "Consultar livro", () ->
                    investidor.http.enviar("GET", "/api/ativos/" + ativo + "/livro-ofertas", null, null));
            if (livro.status() != 200) erros.add("GET livro -> " + livro.status());
            var saldo = medir(tempos, "Consultar saldo", () ->
                    investidor.http.enviar("GET", "/mercado/investidores/me/saldo", null, null));
            if (saldo.status() != 200) erros.add("GET saldo -> " + saldo.status());
        }
    }

    private Medida medir(Map<String, List<Long>> tempos, String operacao, Requisicao requisicao) throws Exception {
        long inicio = System.nanoTime();
        var resposta = requisicao.enviar();
        long duracao = (System.nanoTime() - inicio) / 1_000;
        tempos.computeIfAbsent(operacao, chave -> Collections.synchronizedList(new ArrayList<>())).add(duracao);
        return new Medida(resposta.statusCode(), resposta, duracao);
    }

    private Investidor criarInvestidor(long ativo) throws Exception {
        var http = new HttpTestUtil(port);
        var email = UUID.randomUUID() + "@carga.test";
        assertEquals(201, http.enviar("POST", "/api/auth/cadastro",
                Map.of("nome", "Investidor de carga", "email", email, "senha", "Senha123!"), csrf(http)).statusCode());
        var login = http.enviar("POST", "/api/auth/login", Map.of("email", email, "senha", "Senha123!"), csrf(http));
        long id = http.dados(login).get("usuario").get("id").asLong();
        jdbc.update("update usuario set saldo_caixa = 50000.00 where id = ?", id);
        jdbc.update("insert into posicao (usuario_id, ativo_id, quantidade) values (?, ?, 500)", id, ativo);
        return new Investidor(id, http, csrf(http));
    }

    private Map<String, Object> totais(long ativo) {
        return jdbc.queryForMap("""
                select (select sum(saldo_caixa) from usuario) as caixa,
                       (select coalesce(sum(quantidade), 0) from posicao where ativo_id = ?) as acoes
                """, ativo);
    }

    private void verificarConsistencia(long ativo, Map<String, Object> antes) {
        var depois = totais(ativo);
        assertEquals(0, ((BigDecimal) antes.get("caixa")).compareTo((BigDecimal) depois.get("caixa")),
                "Caixa total divergente após a carga");
        assertEquals(((Number) antes.get("acoes")).intValue(), ((Number) depois.get("acoes")).intValue(),
                "Ações criadas ou perdidas durante a carga");
        assertEquals(0, jdbc.queryForObject("""
                select count(*) from usuario u where u.saldo_reservado <> coalesce((
                    select sum(o.preco_limite * o.quantidade_restante) from ordem o
                    where o.usuario_id = u.id and o.tipo = 'COMPRA' and o.status = 'PENDENTE' and o.reserva_ativa), 0)
                """, Integer.class), "Reserva de saldo divergente da soma das ordens de compra abertas");
        assertEquals(0, jdbc.queryForObject("""
                select count(*) from posicao p where p.quantidade_reservada <> coalesce((
                    select sum(o.quantidade_restante) from ordem o
                    where o.usuario_id = p.usuario_id and o.ativo_id = p.ativo_id and o.tipo = 'VENDA'
                    and o.status = 'PENDENTE' and o.reserva_ativa), 0)
                """, Integer.class), "Reserva de ações divergente da soma das ordens de venda abertas");
        assertEquals(0, jdbc.queryForObject(
                "select count(*) from usuario where saldo_caixa < 0 or saldo_reservado > saldo_caixa", Integer.class));
    }

    private void gravarRelatorio(List<Resultado> resultados) throws Exception {
        var linhas = new ArrayList<String>();
        linhas.add("# Teste de carga simplificado");
        linhas.add("");
        linhas.add("- Executado em: " + LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")));
        linhas.add("- Banco: " + (banco.startsWith("jdbc:postgresql") ? "PostgreSQL" : "H2 em memória"));
        linhas.add("- Máquina: " + Runtime.getRuntime().availableProcessors() + " núcleos, Java " + Runtime.version());
        linhas.add("- Cada investidor mantém um WebSocket aberto e executa " + ITERACOES
                + " ciclos de: enviar ordem (compra ou venda entre R$ 49,50 e R$ 50,50), cancelar a cada 3 ciclos, consultar livro e saldo.");
        linhas.add("- Os 2 agentes automatizados operam ao mesmo tempo (a cada 500 ms e 250 ms).");
        linhas.add("");
        linhas.add("- Os níveis acima de " + limiteNominal + " participantes são de sobrecarga: a consistência continua obrigatória, mas o p95 só é registrado.");
        linhas.add("- CPU e memória são do processo de teste, que roda o servidor e os clientes ao mesmo tempo (amostra a cada 250 ms).");
        linhas.add("");
        linhas.add("| Participantes | Requisições | Erros | Recusadas (409) | Duração (s) | Vazão (req/s) | Média (ms) | p50 (ms) | p95 (ms) | p99 (ms) | Máx. (ms) | Mensagens WS |");
        linhas.add("| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |");
        for (var r : resultados) {
            linhas.add("| %d | %d | %d | %d | %.1f | %.0f | %.1f | %.1f | %.1f | %.1f | %.1f | %d |".formatted(r.participantes(),
                    r.tempos().size(), r.erros(), r.recusadas(), r.duracaoMs() / 1000.0,
                    r.tempos().size() * 1000.0 / r.duracaoMs(), r.media(), r.percentil(50), r.percentil(95),
                    r.percentil(99), r.percentil(100), r.mensagens()));
        }
        linhas.add("");
        linhas.add("| Participantes | Ordens/s | Negociações | Negociações/s | Execução p50 (ms) | Execução p95 (ms) | CPU média (%) | CPU máx. (%) | Heap máx. (MB) |");
        linhas.add("| --- | --- | --- | --- | --- | --- | --- | --- | --- |");
        for (var r : resultados) {
            linhas.add("| %d | %.0f | %d | %.0f | %.1f | %.1f | %.0f | %.0f | %.0f |".formatted(r.participantes(),
                    r.ordensPorSegundo(), r.negociacoes(), r.negociacoes() * 1000.0 / r.duracaoMs(),
                    Resultado.percentil(r.execucoes(), 50), Resultado.percentil(r.execucoes(), 95),
                    r.cpuMedia(), r.cpuMaxima(), r.memoriaMb()));
        }
        linhas.add("");
        var cabecalho = new StringBuilder("| Operação |");
        var separador = new StringBuilder("| --- |");
        for (var r : resultados) {
            cabecalho.append(" p50 com %d (ms) | p95 com %d (ms) |".formatted(r.participantes(), r.participantes()));
            separador.append(" --- | --- |");
        }
        linhas.add(cabecalho.toString());
        linhas.add(separador.toString());
        for (var operacao : resultados.getFirst().porOperacao().keySet()) {
            var linha = new StringBuilder("| " + operacao + " |");
            for (var r : resultados) {
                var valores = r.porOperacao().get(operacao);
                linha.append(" %.1f | %.1f |".formatted(Resultado.percentil(valores, 50), Resultado.percentil(valores, 95)));
            }
            linhas.add(linha.toString());
        }
        linhas.add("");
        linhas.add("Consistência após cada cenário: caixa total e quantidade de ações preservados, reservas iguais às ordens abertas, nenhum saldo negativo.");
        Files.createDirectories(RELATORIO.getParent());
        Files.write(RELATORIO, linhas);
        linhas.forEach(System.out::println);
    }

    private JsonNode csrf(HttpTestUtil http) throws Exception {
        return http.dados(http.enviar("GET", "/api/auth/csrf", null, null));
    }

    @FunctionalInterface
    private interface Requisicao {
        java.net.http.HttpResponse<String> enviar() throws Exception;
    }

    private record Medida(int status, java.net.http.HttpResponse<String> resposta, long duracao) {}

    private static class MonitorRecursos {
        private final com.sun.management.OperatingSystemMXBean sistema =
                (com.sun.management.OperatingSystemMXBean) java.lang.management.ManagementFactory.getOperatingSystemMXBean();
        private final java.lang.management.MemoryMXBean memoria = java.lang.management.ManagementFactory.getMemoryMXBean();
        private final List<Double> cargas = Collections.synchronizedList(new ArrayList<>());
        private volatile long maiorHeap;
        private java.util.concurrent.ScheduledExecutorService agenda;

        void iniciar() {
            agenda = Executors.newSingleThreadScheduledExecutor();
            agenda.scheduleAtFixedRate(() -> {
                double carga = sistema.getProcessCpuLoad();
                if (carga >= 0) cargas.add(carga * 100);
                maiorHeap = Math.max(maiorHeap, memoria.getHeapMemoryUsage().getUsed());
            }, 0, 250, TimeUnit.MILLISECONDS);
        }

        void parar() {
            if (agenda != null) agenda.shutdownNow();
        }

        double cpuMedia() {
            synchronized (cargas) {
                return cargas.stream().mapToDouble(Double::doubleValue).average().orElse(0);
            }
        }

        double cpuMaxima() {
            synchronized (cargas) {
                return cargas.stream().mapToDouble(Double::doubleValue).max().orElse(0);
            }
        }

        double memoriaMaximaMb() {
            return maiorHeap / 1024.0 / 1024.0;
        }
    }

    private record Investidor(long id, HttpTestUtil http, JsonNode csrf) {}

    private record Resultado(int participantes, List<Long> tempos, Map<String, List<Long>> porOperacao, long duracaoMs,
                             int erros, List<String> amostraErros, int recusadas, int mensagens,
                             List<Long> execucoes, long negociacoes, double cpuMedia, double cpuMaxima,
                             double memoriaMb) {
        double ordensPorSegundo() {
            return porOperacao.get("Enviar ordem").size() * 1000.0 / duracaoMs;
        }

        double media() {
            return tempos.stream().mapToLong(Long::longValue).average().orElse(0) / 1000.0;
        }

        double percentil(int p) {
            return percentil(tempos, p);
        }

        static double percentil(List<Long> valores, int p) {
            if (valores.isEmpty()) return 0;
            int indice = (int) Math.ceil(p / 100.0 * valores.size()) - 1;
            return valores.get(Math.max(0, Math.min(indice, valores.size() - 1))) / 1000.0;
        }
    }
}
