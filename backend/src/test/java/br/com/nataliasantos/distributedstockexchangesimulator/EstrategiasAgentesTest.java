package br.com.nataliasantos.distributedstockexchangesimulator;

import br.com.nataliasantos.distributedstockexchangesimulator.core.enums.TipoOrdem;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.agentes.estrategia.CenarioMercado;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.agentes.estrategia.Decisao;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.agentes.estrategia.EstrategiaAgressiva;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.agentes.estrategia.EstrategiaConservadora;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class EstrategiasAgentesTest {
    private final EstrategiaConservadora conservadora = new EstrategiaConservadora();
    private final EstrategiaAgressiva agressiva = new EstrategiaAgressiva();

    @Test
    void mesmoMercadoEstavelProduzComportamentosDiferentes() {
        var cenario = cenario("100.00", "100.00", "98.00", "102.00", List.of(), List.of());

        var decisoesConservador = conservadora.decidir(cenario, new Random(1));
        assertEquals(2, decisoesConservador.size());
        var compra = assertInstanceOf(Decisao.Enviar.class, decisoesConservador.get(0));
        var venda = assertInstanceOf(Decisao.Enviar.class, decisoesConservador.get(1));
        assertEquals(TipoOrdem.COMPRA, compra.tipo());
        assertEquals(new BigDecimal("99.00"), compra.preco());
        assertEquals(TipoOrdem.VENDA, venda.tipo());
        assertEquals(new BigDecimal("101.00"), venda.preco());
        assertTrue(compra.quantidade() >= 1 && compra.quantidade() <= 3);

        assertTrue(agressiva.decidir(cenario, new Random(1)).isEmpty());
    }

    @Test
    void conservadorMantemOfertasProximasDoAlvo() {
        var abertas = List.of(new CenarioMercado.OrdemAberta(1L, TipoOrdem.COMPRA, new BigDecimal("99.10"), 2),
                new CenarioMercado.OrdemAberta(2L, TipoOrdem.VENDA, new BigDecimal("100.80"), 2));
        var cenario = cenario("100.00", "100.00", null, null, List.of(), abertas);
        assertTrue(conservadora.decidir(cenario, new Random(1)).isEmpty());
    }

    @Test
    void conservadorReposicionaOfertasQuandoAReferenciaCai() {
        var abertas = List.of(new CenarioMercado.OrdemAberta(1L, TipoOrdem.COMPRA, new BigDecimal("99.00"), 3),
                new CenarioMercado.OrdemAberta(2L, TipoOrdem.VENDA, new BigDecimal("101.00"), 3));
        var cenario = new CenarioMercado(1L, "TST3", new BigDecimal("100.00"), new BigDecimal("85.00"), null, null,
                List.of(), BigDecimal.ZERO, 0, abertas);

        var decisoes = conservadora.decidir(cenario, new Random(1));
        assertEquals(1L, assertInstanceOf(Decisao.Cancelar.class, decisoes.get(0)).ordemId());
        assertEquals(2L, assertInstanceOf(Decisao.Cancelar.class, decisoes.get(1)).ordemId());
        assertEquals(new BigDecimal("84.15"), assertInstanceOf(Decisao.Enviar.class, decisoes.get(2)).preco());
        assertEquals(new BigDecimal("85.85"), assertInstanceOf(Decisao.Enviar.class, decisoes.get(3)).preco());
    }

    @Test
    void agressivoVendeContraAMelhorCompraQuandoAReferenciaCai() {
        var cenario = cenario("100.00", "85.00", "99.00", "101.00", List.of(), List.of());
        var decisoes = agressiva.decidir(cenario, new Random(1));
        assertEquals(1, decisoes.size());
        var venda = assertInstanceOf(Decisao.Enviar.class, decisoes.getFirst());
        assertEquals(TipoOrdem.VENDA, venda.tipo());
        assertEquals(new BigDecimal("99.00"), venda.preco());
        assertTrue(venda.quantidade() >= 5 && venda.quantidade() <= 15);
        assertTrue(venda.motivo().startsWith("Tendência de queda"));
    }

    @Test
    void agressivoPriorizaAReferenciaSobreATendenciaRecente() {
        var ultimos = List.of(new BigDecimal("104.00"), new BigDecimal("100.00"), new BigDecimal("100.00"),
                new BigDecimal("100.00"));
        var cenario = cenario("104.00", "88.00", "103.00", "105.00", ultimos, List.of());
        var venda = assertInstanceOf(Decisao.Enviar.class, agressiva.decidir(cenario, new Random(1)).getFirst());
        assertEquals(TipoOrdem.VENDA, venda.tipo());
        assertEquals(new BigDecimal("103.00"), venda.preco());
    }

    @Test
    void agressivoCompraQuandoOsUltimosNegociosSobem() {
        var ultimos = List.of(new BigDecimal("103.00"), new BigDecimal("100.00"), new BigDecimal("100.00"),
                new BigDecimal("100.00"));
        var cenario = cenario("103.00", "103.00", "102.00", "104.00", ultimos, List.of());
        var compra = assertInstanceOf(Decisao.Enviar.class, agressiva.decidir(cenario, new Random(1)).getFirst());
        assertEquals(TipoOrdem.COMPRA, compra.tipo());
        assertEquals(new BigDecimal("104.00"), compra.preco());
        assertEquals(0, new BigDecimal("0.03").compareTo(EstrategiaAgressiva.tendencia(ultimos)));
    }

    @Test
    void agressivoNaoMantemOrdensParadasNoLivro() {
        var abertas = List.of(new CenarioMercado.OrdemAberta(7L, TipoOrdem.VENDA, new BigDecimal("99.00"), 4));
        var cenario = cenario("100.00", "100.00", null, null, List.of(), abertas);
        var decisoes = agressiva.decidir(cenario, new Random(1));
        assertEquals(1, decisoes.size());
        assertEquals(7L, assertInstanceOf(Decisao.Cancelar.class, decisoes.getFirst()).ordemId());
    }

    @Test
    void agressivoNaoOperaSemContraparteOuSemRecursos() {
        assertTrue(agressiva.decidir(cenario("100.00", "85.00", null, "101.00", List.of(), List.of()), new Random(1)).isEmpty());
        var semAcoes = new CenarioMercado(1L, "TST3", new BigDecimal("100.00"), new BigDecimal("85.00"),
                new BigDecimal("99.00"), null, List.of(), new BigDecimal("1000.00"), 0, List.of());
        assertTrue(agressiva.decidir(semAcoes, new Random(1)).isEmpty());
    }

    private CenarioMercado cenario(String preco, String referencia, String melhorCompra, String melhorVenda,
                                   List<BigDecimal> ultimos, List<CenarioMercado.OrdemAberta> abertas) {
        return new CenarioMercado(1L, "TST3", new BigDecimal(preco), new BigDecimal(referencia),
                melhorCompra == null ? null : new BigDecimal(melhorCompra),
                melhorVenda == null ? null : new BigDecimal(melhorVenda),
                ultimos, new BigDecimal("10000.00"), 100, abertas);
    }
}
