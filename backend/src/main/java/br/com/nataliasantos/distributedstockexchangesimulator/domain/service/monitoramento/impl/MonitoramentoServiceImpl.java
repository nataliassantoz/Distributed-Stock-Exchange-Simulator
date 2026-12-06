package br.com.nataliasantos.distributedstockexchangesimulator.domain.service.monitoramento.impl;

import br.com.nataliasantos.distributedstockexchangesimulator.api.dto.monitoramento.MonitoramentoDTO;
import br.com.nataliasantos.distributedstockexchangesimulator.api.utils.ApiResult;
import br.com.nataliasantos.distributedstockexchangesimulator.api.utils.ApiResultUtil;
import br.com.nataliasantos.distributedstockexchangesimulator.core.observabilidade.MetricasMercado;
import br.com.nataliasantos.distributedstockexchangesimulator.core.seguranca.AuditoriaSeguranca;
import br.com.nataliasantos.distributedstockexchangesimulator.core.seguranca.EventoSeguranca;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.monitoramento.MonitoramentoService;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;

import java.lang.management.ManagementFactory;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.Collection;
import java.util.concurrent.TimeUnit;

@Service
@RequiredArgsConstructor
public class MonitoramentoServiceImpl implements MonitoramentoService {
    private static final long MB = 1024 * 1024;

    private final MeterRegistry registro;
    private final ApiResultUtil<MonitoramentoDTO.Response.Resumo> resultUtil;

    @Override
    public ResponseEntity<ApiResult<MonitoramentoDTO.Response.Resumo>> resumo() {
        long aceitas = execucoes("registrar", "aceita");
        long duplicadas = execucoes("registrar", "duplicada");
        long recusadas = execucoes("registrar", "recusada");
        long erros = execucoes("registrar", "erro") + execucoes("cancelar", "erro");
        var ordens = new MonitoramentoDTO.Response.Ordens(aceitas + duplicadas + recusadas + execucoes("registrar", "erro"),
                aceitas, duplicadas, recusadas, erros, execucoes("cancelar", "cancelada"),
                execucoes("cancelar", "recusada"));

        var negociacoes = new MonitoramentoDTO.Response.Negociacoes((long) contador(MetricasMercado.NEGOCIACOES, null),
                BigDecimal.valueOf(contador(MetricasMercado.VOLUME, null)).setScale(2, RoundingMode.HALF_UP));
        var tempoReal = new MonitoramentoDTO.Response.TempoReal((long) medidor(MetricasMercado.CONEXOES, 0),
                (long) medidor(MetricasMercado.INVESTIDORES, 0), (long) contador(MetricasMercado.NOTIFICACOES, "ordem"),
                (long) contador(MetricasMercado.NOTIFICACOES, "mercado"));

        var memoria = Runtime.getRuntime();
        var recursos = new MonitoramentoDTO.Response.Recursos((memoria.totalMemory() - memoria.freeMemory()) / MB,
                memoria.maxMemory() / MB, ManagementFactory.getThreadMXBean().getThreadCount(),
                memoria.availableProcessors(), opcional("process.cpu.usage"),
                inteiro(opcional("hikaricp.connections.active")), inteiro(opcional("hikaricp.connections.idle")),
                inteiro(opcional("hikaricp.connections.pending")));

        var resumo = new MonitoramentoDTO.Response.Resumo(Instant.now(),
                ManagementFactory.getRuntimeMXBean().getUptime() / 1000, ordens,
                latencia(registro.find(MetricasMercado.PROCESSAMENTO).tags("operacao", "registrar", "resultado", "aceita").timer()),
                latencia(registro.find(MetricasMercado.PROCESSAMENTO).tags("operacao", "cancelar", "resultado", "cancelada").timer()),
                negociacoes, tempoReal, recursos, new MonitoramentoDTO.Response.Seguranca(
                        seguranca(EventoSeguranca.ACESSO_NEGADO), seguranca(EventoSeguranca.CAMPO_NAO_PERMITIDO),
                        seguranca(EventoSeguranca.CSRF_INVALIDO), seguranca(EventoSeguranca.LOGIN_RECUSADO),
                        seguranca(EventoSeguranca.LOGIN_BLOQUEADO)));
        return resultUtil.resultSucesso(HttpStatus.OK, resumo);
    }

    private long seguranca(EventoSeguranca evento) {
        return (long) registro.find(AuditoriaSeguranca.METRICA).tag("evento", evento.name()).counters().stream()
                .mapToDouble(Counter::count).sum();
    }

    private long execucoes(String operacao, String resultado) {
        var timer = registro.find(MetricasMercado.PROCESSAMENTO).tags("operacao", operacao, "resultado", resultado).timer();
        return timer == null ? 0 : timer.count();
    }

    private double contador(String nome, String tipo) {
        var busca = registro.find(nome);
        if (tipo != null) {
            busca = busca.tag("tipo", tipo);
        }
        return busca.counters().stream().mapToDouble(Counter::count).sum();
    }

    private double medidor(String nome, double padrao) {
        var gauge = registro.find(nome).gauge();
        return gauge == null ? padrao : gauge.value();
    }

    private Double opcional(String nome) {
        Collection<Gauge> gauges = registro.find(nome).gauges();
        if (gauges.isEmpty()) {
            return null;
        }
        double soma = gauges.stream().mapToDouble(Gauge::value).filter(valor -> !Double.isNaN(valor)).sum();
        return arredondar(soma);
    }

    private static Long inteiro(Double valor) {
        return valor == null ? null : Math.round(valor);
    }

    private static MonitoramentoDTO.Response.Latencia latencia(Timer timer) {
        if (timer == null || timer.count() == 0) {
            return new MonitoramentoDTO.Response.Latencia(0, null, null, null, null, null);
        }
        Double p50 = null;
        Double p95 = null;
        Double p99 = null;
        for (var percentil : timer.takeSnapshot().percentileValues()) {
            double valor = arredondar(percentil.value(TimeUnit.MILLISECONDS));
            if (percentil.percentile() == 0.5) {
                p50 = valor;
            } else if (percentil.percentile() == 0.95) {
                p95 = valor;
            } else if (percentil.percentile() == 0.99) {
                p99 = valor;
            }
        }
        return new MonitoramentoDTO.Response.Latencia(timer.count(), arredondar(timer.mean(TimeUnit.MILLISECONDS)),
                p50, p95, p99, arredondar(timer.max(TimeUnit.MILLISECONDS)));
    }

    private static double arredondar(double valor) {
        return Math.round(valor * 100) / 100.0;
    }
}
