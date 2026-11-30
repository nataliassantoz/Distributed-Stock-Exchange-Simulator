package br.com.nataliasantos.distributedstockexchangesimulator;

import br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.orderbook.OrderBook;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.orderbook.utils.OrderBookUtil;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class OrderBookTest {
    @Test
    void retornaMelhoresPrecosDoCenarioDaIssue() {
        var compras = new OrderBook.BuyOrders(List.of(oferta(1L, "101.00"), oferta(2L, "100.00")));
        var vendas = new OrderBook.SellOrders(List.of(oferta(3L, "102.00"), oferta(4L, "103.00")));
        var livro = new OrderBook(10L, compras, vendas);

        assertEquals(new BigDecimal("101.00"), livro.getBestBid());
        assertEquals(new BigDecimal("102.00"), livro.getBestAsk());
    }

    @Test
    void retornaAusenciaDePrecoNoLadoSemOfertas() {
        var compra = oferta(1L, "101.00");
        var venda = oferta(2L, "102.00");
        var somenteCompras = new OrderBook(10L, new OrderBook.BuyOrders(List.of(compra)),
                new OrderBook.SellOrders(List.of()));
        var somenteVendas = new OrderBook(10L, new OrderBook.BuyOrders(List.of()),
                new OrderBook.SellOrders(List.of(venda)));

        assertEquals(compra.preco(), somenteCompras.getBestBid());
        assertNull(somenteCompras.getBestAsk());
        assertNull(somenteVendas.getBestBid());
        assertEquals(venda.preco(), somenteVendas.getBestAsk());
    }

    private OrderBook.Oferta oferta(long id, String preco) {
        return new OrderBook.Oferta(id, 3L, new BigDecimal(preco), 1, 1, id);
    }

    @Test
    void preservaAsFilasEAsQuantidadesRestantesDaConsulta() {
        var compra = new OrderBook.Oferta(1L, 3L, new BigDecimal("100.00"), 5, 2, 1L);
        var venda = new OrderBook.Oferta(2L, 4L, new BigDecimal("105.00"), 8, 8, 2L);
        var compras = new ArrayList<>(List.of(compra));
        var vendas = new ArrayList<>(List.of(venda));
        var livro = new OrderBook(10L, new OrderBook.BuyOrders(compras), new OrderBook.SellOrders(vendas));

        compras.clear();
        vendas.clear();
        assertEquals(List.of(compra), livro.compras().ordens());
        assertEquals(List.of(venda), livro.vendas().ordens());
        assertThrows(UnsupportedOperationException.class, () -> livro.compras().ordens().clear());

        var resposta = OrderBookUtil.paraResponse(livro);
        assertEquals(10L, resposta.ativo());
        assertEquals(2, resposta.compras().getFirst().quantidadeRestante());
        assertEquals(venda.preco(), resposta.vendas().getFirst().preco());
    }
}
