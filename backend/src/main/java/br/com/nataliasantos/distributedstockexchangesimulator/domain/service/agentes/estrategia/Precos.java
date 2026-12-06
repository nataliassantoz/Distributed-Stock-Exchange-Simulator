package br.com.nataliasantos.distributedstockexchangesimulator.domain.service.agentes.estrategia;

import br.com.nataliasantos.distributedstockexchangesimulator.core.enums.TipoOrdem;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.text.NumberFormat;
import java.util.List;
import java.util.Locale;

public final class Precos {
    private static final BigDecimal MINIMO = new BigDecimal("0.01");
    private static final Locale BRASIL = Locale.forLanguageTag("pt-BR");

    private Precos() {}

    public static BigDecimal arredondar(BigDecimal valor) {
        return valor.setScale(2, RoundingMode.HALF_UP).max(MINIMO);
    }

    public static BigDecimal variacao(BigDecimal valor, BigDecimal base) {
        return valor.subtract(base).divide(base, MathContext.DECIMAL64);
    }

    public static String moeda(BigDecimal valor) {
        return NumberFormat.getCurrencyInstance(BRASIL).format(valor).replace(' ', ' ');
    }

    public static String percentual(BigDecimal fracao) {
        var formato = NumberFormat.getNumberInstance(BRASIL);
        formato.setMinimumFractionDigits(1);
        formato.setMaximumFractionDigits(1);
        return formato.format(fracao.abs().movePointRight(2)) + "%";
    }

    public static BigDecimal reservado(List<CenarioMercado.OrdemAberta> canceladas, TipoOrdem tipo) {
        return canceladas.stream().filter(ordem -> ordem.tipo() == tipo)
                .map(ordem -> tipo == TipoOrdem.COMPRA
                        ? ordem.preco().multiply(BigDecimal.valueOf(ordem.quantidadeRestante()))
                        : BigDecimal.valueOf(ordem.quantidadeRestante()))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
