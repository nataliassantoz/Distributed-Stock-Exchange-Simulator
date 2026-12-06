package br.com.nataliasantos.distributedstockexchangesimulator.core.seguranca;

import br.com.nataliasantos.distributedstockexchangesimulator.core.observabilidade.CorrelacaoFilter;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
public class AuditoriaSeguranca {
    public static final String LOGGER = "mercado.seguranca";
    public static final String METRICA = "mercado.seguranca.bloqueios";
    private static final Logger log = LoggerFactory.getLogger(LOGGER);

    private final MeterRegistry registro;

    public void registrar(EventoSeguranca evento, Long usuarioId, Object... pares) {
        var detalhes = new LinkedHashMap<String, Object>();
        for (int i = 0; i + 1 < pares.length; i += 2) {
            if (pares[i + 1] != null) {
                detalhes.put(pares[i].toString(), pares[i + 1]);
            }
        }
        Counter.builder(METRICA)
                .description("Tentativas rejeitadas pelas validações de segurança")
                .tag("evento", evento.name())
                .register(registro)
                .increment();
        var linha = log.atWarn().addKeyValue("evento", evento.name());
        if (usuarioId != null) {
            linha = linha.addKeyValue("usuarioId", usuarioId);
        }
        for (Map.Entry<String, Object> detalhe : detalhes.entrySet()) {
            linha = linha.addKeyValue(detalhe.getKey(), detalhe.getValue());
        }
        linha.log("{} usuario={} correlacao={} {}", evento, usuarioId == null ? "-" : usuarioId,
                CorrelacaoFilter.atual(), detalhes.entrySet().stream()
                        .map(detalhe -> detalhe.getKey() + "=" + detalhe.getValue())
                        .collect(Collectors.joining(" ")));
    }
}
