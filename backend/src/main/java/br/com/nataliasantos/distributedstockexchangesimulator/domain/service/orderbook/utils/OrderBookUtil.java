package br.com.nataliasantos.distributedstockexchangesimulator.domain.service.orderbook.utils;

import br.com.nataliasantos.distributedstockexchangesimulator.api.dto.orderbook.OrderBookDTO;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.orderbook.OrderBook;

public final class OrderBookUtil {
    private OrderBookUtil() {}

    public static OrderBookDTO paraResponse(OrderBook livro) {
        return new OrderBookDTO(livro.ativoId(),
                livro.compras().ordens().stream().map(OrderBookUtil::paraOferta).toList(),
                livro.vendas().ordens().stream().map(OrderBookUtil::paraOferta).toList(),
                livro.getBestBid(), livro.getBestAsk());
    }

    private static OrderBookDTO.Oferta paraOferta(OrderBook.Oferta oferta) {
        return new OrderBookDTO.Oferta(oferta.id(), oferta.preco(), oferta.quantidadeRestante());
    }
}
