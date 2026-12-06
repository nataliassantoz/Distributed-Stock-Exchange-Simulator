package br.com.nataliasantos.distributedstockexchangesimulator.api.dto.orderbook;

import java.math.BigDecimal;
import java.util.List;

public record OrderBookDTO(Long ativo, List<Oferta> compras, List<Oferta> vendas,
                           BigDecimal bestBid, BigDecimal bestAsk) {
    public record Oferta(Long id, BigDecimal preco, int quantidadeRestante) {}
}
