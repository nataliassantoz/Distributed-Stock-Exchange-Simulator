package br.com.nataliasantos.distributedstockexchangesimulator.domain.service.ordens.utils;

import br.com.nataliasantos.distributedstockexchangesimulator.api.dto.ordem.OrdemDTO;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.ordem.Ordem;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.orderbook.OrderBook;

public final class OrdensUtil {
    private OrdensUtil() {}

    public static OrdemDTO.Response.Ordem paraResponse(Ordem ordem) {
        return new OrdemDTO.Response.Ordem(ordem.getId(), ordem.getInvestidor().getId(),
                ordem.getAtivo().getId(), ordem.getAtivo().getTicker(), ordem.getTipo(), ordem.getQuantidade(),
                ordem.getQuantidadeRestante(), ordem.getPreco(), ordem.getStatus(), ordem.getDataHora());
    }

    public static OrderBook.Oferta paraOferta(Ordem ordem) {
        return new OrderBook.Oferta(ordem.getId(), ordem.getInvestidor().getId(), ordem.getPreco(),
                ordem.getQuantidade(), ordem.getQuantidadeRestante(), ordem.getSequenciaChegada());
    }
}
