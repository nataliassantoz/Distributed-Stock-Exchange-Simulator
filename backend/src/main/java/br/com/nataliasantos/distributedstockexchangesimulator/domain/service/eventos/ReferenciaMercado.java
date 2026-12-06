package br.com.nataliasantos.distributedstockexchangesimulator.domain.service.eventos;

import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.agentes.estrategia.Precos;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

@Component
public class ReferenciaMercado {
    private static final BigDecimal ACOMPANHAMENTO = new BigDecimal("0.03");
    private static final BigDecimal CEM = BigDecimal.valueOf(100);

    private final ConcurrentMap<Long, BigDecimal> referencias = new ConcurrentHashMap<>();

    public record Ajuste(BigDecimal anterior, BigDecimal atual) {}

    public BigDecimal consultar(Long ativoId, BigDecimal precoAtual) {
        return referencias.computeIfAbsent(ativoId, id -> precoAtual);
    }

    public Ajuste aplicarQueda(Long ativoId, BigDecimal precoAtual, BigDecimal percentual) {
        var anterior = consultar(ativoId, precoAtual);
        var fator = BigDecimal.ONE.subtract(percentual.divide(CEM));
        var atual = Precos.arredondar(anterior.multiply(fator));
        referencias.put(ativoId, atual);
        return new Ajuste(anterior, atual);
    }

    public void acompanhar(Long ativoId, BigDecimal precoAtual) {
        referencias.merge(ativoId, precoAtual, (referencia, preco) ->
                Precos.arredondar(referencia.add(preco.subtract(referencia).multiply(ACOMPANHAMENTO))));
    }
}
