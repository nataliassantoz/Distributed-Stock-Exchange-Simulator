package br.com.nataliasantos.distributedstockexchangesimulator.core.observabilidade;

import br.com.nataliasantos.distributedstockexchangesimulator.core.enums.EtapaOrdem;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.ordem.Ordem;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

@Component
public class RastroOrdem {
    public static final String LOGGER = "mercado.ordens";
    private static final Logger log = LoggerFactory.getLogger(LOGGER);

    private final int capacidade;
    private final ConcurrentLinkedDeque<Registro> registros = new ConcurrentLinkedDeque<>();
    private final AtomicInteger tamanho = new AtomicInteger();

    public RastroOrdem(@Value("${mercado.observabilidade.capacidade-rastro:20000}") int capacidade) {
        this.capacidade = capacidade;
    }

    public record Registro(Instant momento, EtapaOrdem etapa, String rastreio, Long ordemId, Long investidorId,
                           String codigoAtivo, String correlacaoId, Map<String, Object> detalhes) {}

    public static String novoRastreio() {
        return "ORD-" + UUID.randomUUID().toString().replace("-", "").substring(0, 16).toUpperCase();
    }

    public static Map<String, Object> detalhes(Object... pares) {
        var mapa = new LinkedHashMap<String, Object>();
        for (int i = 0; i + 1 < pares.length; i += 2) {
            mapa.put(pares[i].toString(), pares[i + 1]);
        }
        return mapa;
    }

    public void registrar(EtapaOrdem etapa, Ordem ordem, Map<String, Object> detalhes) {
        registrar(etapa, ordem.getRastreio(), ordem.getId(), ordem.getInvestidor().getId(),
                ordem.getAtivo().getTicker(), detalhes);
    }

    public void registrar(EtapaOrdem etapa, String rastreio, Long ordemId, Long investidorId, String codigoAtivo,
                          Map<String, Object> detalhes) {
        var limpos = Collections.unmodifiableMap(detalhes.entrySet().stream()
                .filter(entrada -> entrada.getValue() != null)
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue, (a, b) -> b, LinkedHashMap::new)));
        var registro = new Registro(Instant.now(), etapa, rastreio, ordemId, investidorId, codigoAtivo,
                CorrelacaoFilter.atual(), limpos);
        guardar(registro);
        escrever(registro);
    }

    public List<Registro> doRastreio(String rastreio) {
        return filtrar(registro -> rastreio.equals(registro.rastreio()));
    }

    public List<Registro> daOrdem(Long ordemId) {
        return filtrar(registro -> ordemId.equals(registro.ordemId()));
    }

    private List<Registro> filtrar(java.util.function.Predicate<Registro> filtro) {
        var encontrados = new ArrayList<Registro>();
        for (var registro : registros) {
            if (filtro.test(registro)) {
                encontrados.add(registro);
            }
        }
        return encontrados;
    }

    private void guardar(Registro registro) {
        registros.addLast(registro);
        if (tamanho.incrementAndGet() > capacidade && registros.pollFirst() != null) {
            tamanho.decrementAndGet();
        }
    }

    private void escrever(Registro registro) {
        var evento = registro.etapa() == EtapaOrdem.ORDER_REJECTED ? log.atWarn() : log.atInfo();
        evento = evento.addKeyValue("evento", registro.etapa().name())
                .addKeyValue("rastreio", registro.rastreio());
        if (registro.ordemId() != null) {
            evento = evento.addKeyValue("ordemId", registro.ordemId());
        }
        if (registro.investidorId() != null) {
            evento = evento.addKeyValue("investidorId", registro.investidorId());
        }
        if (registro.codigoAtivo() != null) {
            evento = evento.addKeyValue("ativo", registro.codigoAtivo());
        }
        for (var detalhe : registro.detalhes().entrySet()) {
            evento = evento.addKeyValue(detalhe.getKey(), detalhe.getValue());
        }
        var resumo = registro.detalhes().entrySet().stream()
                .map(detalhe -> detalhe.getKey() + "=" + detalhe.getValue())
                .collect(Collectors.joining(" "));
        evento.log("{} rastreio={} ordem={} {}{}", registro.etapa(), registro.rastreio(),
                Objects.requireNonNullElse(registro.ordemId(), "-"),
                Objects.requireNonNullElse(registro.codigoAtivo(), ""),
                resumo.isEmpty() ? "" : " " + resumo);
    }
}
