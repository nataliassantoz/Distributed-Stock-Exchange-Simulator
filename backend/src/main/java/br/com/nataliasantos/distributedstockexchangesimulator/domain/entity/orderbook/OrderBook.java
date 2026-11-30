package br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.orderbook;

import java.math.BigDecimal;
import java.util.List;

public record OrderBook(Long ativoId, BuyOrders compras, SellOrders vendas) {
    public record BuyOrders(List<Oferta> ordens) {
        public BuyOrders {
            ordens = List.copyOf(ordens);
        }
    }

    public record SellOrders(List<Oferta> ordens) {
        public SellOrders {
            ordens = List.copyOf(ordens);
        }
    }

    public record Oferta(Long id, Long investidorId, BigDecimal preco, int quantidadeOriginal,
                         int quantidadeRestante, long sequenciaChegada) {}
}
