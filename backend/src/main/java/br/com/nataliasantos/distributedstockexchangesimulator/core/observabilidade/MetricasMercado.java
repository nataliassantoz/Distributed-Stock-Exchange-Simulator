package br.com.nataliasantos.distributedstockexchangesimulator.core.observabilidade;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.function.Supplier;

@Component
public class MetricasMercado {
    public static final String PROCESSAMENTO = "mercado.ordens.processamento";
    public static final String NEGOCIACOES = "mercado.negociacoes";
    public static final String VOLUME = "mercado.negociacoes.volume";
    public static final String NOTIFICACOES = "mercado.notificacoes";
    public static final String CONEXOES = "mercado.websocket.conexoes";
    public static final String INVESTIDORES = "mercado.websocket.investidores";

    private final MeterRegistry registro;
    private final Counter negociacoes;
    private final Counter volume;

    public MetricasMercado(MeterRegistry registro) {
        this.registro = registro;
        this.negociacoes = Counter.builder(NEGOCIACOES)
                .description("Negociações executadas pelo Matching Engine")
                .register(registro);
        this.volume = Counter.builder(VOLUME)
                .description("Volume financeiro negociado em reais")
                .baseUnit("reais")
                .register(registro);
    }

    public void observar(String nome, String descricao, Supplier<Number> valor) {
        Gauge.builder(nome, valor).description(descricao).register(registro);
    }

    public Timer.Sample iniciar() {
        return Timer.start(registro);
    }

    public void concluir(Timer.Sample amostra, String operacao, String resultado) {
        amostra.stop(Timer.builder(PROCESSAMENTO)
                .description("Tempo para processar uma ordem, do recebimento à resposta")
                .tag("operacao", operacao)
                .tag("resultado", resultado)
                .publishPercentiles(0.5, 0.95, 0.99)
                .distributionStatisticExpiry(Duration.ofMinutes(5))
                .register(registro));
    }

    public void negociacao(int quantidade, BigDecimal preco) {
        negociacoes.increment();
        volume.increment(preco.multiply(BigDecimal.valueOf(quantidade)).doubleValue());
    }

    public void notificacao(String tipo, int entregues) {
        Counter.builder(NOTIFICACOES)
                .description("Mensagens de tempo real entregues aos clientes")
                .tag("tipo", tipo)
                .register(registro)
                .increment(entregues);
    }
}
