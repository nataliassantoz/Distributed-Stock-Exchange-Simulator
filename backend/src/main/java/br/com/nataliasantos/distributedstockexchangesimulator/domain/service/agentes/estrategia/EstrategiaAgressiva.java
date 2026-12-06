package br.com.nataliasantos.distributedstockexchangesimulator.domain.service.agentes.estrategia;

import br.com.nataliasantos.distributedstockexchangesimulator.core.enums.PerfilAgente;
import br.com.nataliasantos.distributedstockexchangesimulator.core.enums.TipoOrdem;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.random.RandomGenerator;

@Component
public class EstrategiaAgressiva implements Estrategia {
    static final BigDecimal LIMIAR_DESVIO = new BigDecimal("0.02");
    static final BigDecimal LIMIAR_TENDENCIA = new BigDecimal("0.01");
    static final int JANELA = 5;

    @Override
    public PerfilAgente perfil() {
        return PerfilAgente.AGRESSIVO;
    }

    @Override
    public List<Decisao> decidir(CenarioMercado cenario, RandomGenerator aleatorio) {
        var decisoes = new ArrayList<Decisao>();
        for (var ordem : cenario.ordensAbertas()) {
            decisoes.add(new Decisao.Cancelar(ordem.id(), "Ordem de " + Precos.moeda(ordem.preco())
                    + " não executada de imediato; o agente agressivo não mantém ofertas no livro"));
        }

        var desvio = Precos.variacao(cenario.precoReferencia(), cenario.precoAtual());
        var tendencia = tendencia(cenario.ultimosPrecos());
        boolean pelaReferencia = desvio.abs().compareTo(LIMIAR_DESVIO) >= 0;
        var sinal = pelaReferencia ? desvio.signum() : tendencia.abs().compareTo(LIMIAR_TENDENCIA) >= 0 ? tendencia.signum() : 0;
        if (sinal == 0) {
            return decisoes;
        }
        boolean queda = sinal < 0;
        boolean alta = sinal > 0;

        int desejada = 5 + aleatorio.nextInt(11);
        var motivo = motivo(queda, desvio, tendencia, cenario);
        if (queda && cenario.melhorCompra() != null) {
            int acoes = cenario.acoesDisponiveis()
                    + Precos.reservado(cenario.ordensAbertas(), TipoOrdem.VENDA).intValue();
            int quantidade = Math.min(desejada, acoes);
            if (quantidade > 0) {
                decisoes.add(new Decisao.Enviar(TipoOrdem.VENDA, quantidade, cenario.melhorCompra(), motivo));
            }
        } else if (alta && cenario.melhorVenda() != null) {
            var saldo = cenario.saldoDisponivel().add(Precos.reservado(cenario.ordensAbertas(), TipoOrdem.COMPRA));
            int possivel = saldo.divide(cenario.melhorVenda(), 0, RoundingMode.DOWN).min(BigDecimal.valueOf(desejada)).intValue();
            if (possivel > 0) {
                decisoes.add(new Decisao.Enviar(TipoOrdem.COMPRA, possivel, cenario.melhorVenda(), motivo));
            }
        }
        return decisoes;
    }

    public static BigDecimal tendencia(List<BigDecimal> ultimosPrecos) {
        if (ultimosPrecos.size() < 3) {
            return BigDecimal.ZERO;
        }
        var anteriores = ultimosPrecos.subList(1, Math.min(ultimosPrecos.size(), JANELA + 1));
        var media = anteriores.stream().reduce(BigDecimal.ZERO, BigDecimal::add)
                .divide(BigDecimal.valueOf(anteriores.size()), MathContext.DECIMAL64);
        return Precos.variacao(ultimosPrecos.getFirst(), media);
    }

    private String motivo(boolean queda, BigDecimal desvio, BigDecimal tendencia, CenarioMercado cenario) {
        var direcao = queda ? "Tendência de queda" : "Tendência de alta";
        if (desvio.abs().compareTo(LIMIAR_DESVIO) >= 0) {
            return direcao + ": referência de " + Precos.moeda(cenario.precoReferencia()) + " está "
                    + Precos.percentual(desvio) + (queda ? " abaixo" : " acima") + " do preço atual de "
                    + Precos.moeda(cenario.precoAtual());
        }
        return direcao + ": últimos negócios " + (queda ? "caíram " : "subiram ") + Precos.percentual(tendencia)
                + " em relação à média";
    }
}
