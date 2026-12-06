package br.com.nataliasantos.distributedstockexchangesimulator.domain.service.agentes.estrategia;

import br.com.nataliasantos.distributedstockexchangesimulator.core.enums.PerfilAgente;
import br.com.nataliasantos.distributedstockexchangesimulator.core.enums.TipoOrdem;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.random.RandomGenerator;

@Component
public class EstrategiaConservadora implements Estrategia {
    static final BigDecimal MARGEM = new BigDecimal("0.01");
    static final BigDecimal TOLERANCIA = new BigDecimal("0.015");

    @Override
    public PerfilAgente perfil() {
        return PerfilAgente.CONSERVADOR;
    }

    @Override
    public List<Decisao> decidir(CenarioMercado cenario, RandomGenerator aleatorio) {
        var referencia = cenario.precoReferencia();
        var alvoCompra = Precos.arredondar(referencia.multiply(BigDecimal.ONE.subtract(MARGEM)));
        var alvoVenda = Precos.arredondar(referencia.multiply(BigDecimal.ONE.add(MARGEM)));
        int quantidade = 1 + aleatorio.nextInt(3);

        var decisoes = new ArrayList<Decisao>();
        var canceladas = new ArrayList<CenarioMercado.OrdemAberta>();
        boolean cotandoCompra = revisar(cenario, TipoOrdem.COMPRA, alvoCompra, decisoes, canceladas);
        boolean cotandoVenda = revisar(cenario, TipoOrdem.VENDA, alvoVenda, decisoes, canceladas);

        var saldo = cenario.saldoDisponivel().add(Precos.reservado(canceladas, TipoOrdem.COMPRA));
        if (!cotandoCompra && saldo.compareTo(alvoCompra.multiply(BigDecimal.valueOf(quantidade))) >= 0) {
            decisoes.add(new Decisao.Enviar(TipoOrdem.COMPRA, quantidade, alvoCompra,
                    "Oferta de compra 1% abaixo da referência de " + Precos.moeda(referencia)));
        }
        int acoes = cenario.acoesDisponiveis() + Precos.reservado(canceladas, TipoOrdem.VENDA).intValue();
        if (!cotandoVenda && acoes >= quantidade) {
            decisoes.add(new Decisao.Enviar(TipoOrdem.VENDA, quantidade, alvoVenda,
                    "Oferta de venda 1% acima da referência de " + Precos.moeda(referencia)));
        }
        return decisoes;
    }

    private boolean revisar(CenarioMercado cenario, TipoOrdem lado, BigDecimal alvo, List<Decisao> decisoes,
                            List<CenarioMercado.OrdemAberta> canceladas) {
        boolean mantida = false;
        for (var ordem : cenario.ordensAbertas()) {
            if (ordem.tipo() != lado) {
                continue;
            }
            if (!mantida && Precos.variacao(ordem.preco(), alvo).abs().compareTo(TOLERANCIA) <= 0) {
                mantida = true;
                continue;
            }
            canceladas.add(ordem);
            decisoes.add(new Decisao.Cancelar(ordem.id(), "Oferta de " + Precos.moeda(ordem.preco())
                    + " distante do novo alvo de " + Precos.moeda(alvo)));
        }
        return mantida;
    }
}
