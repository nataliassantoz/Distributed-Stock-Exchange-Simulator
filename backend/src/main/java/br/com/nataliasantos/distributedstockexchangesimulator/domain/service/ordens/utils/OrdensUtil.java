package br.com.nataliasantos.distributedstockexchangesimulator.domain.service.ordens.utils;

import br.com.nataliasantos.distributedstockexchangesimulator.api.dto.ordem.OrdemDTO;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.mercado.OrdemAtualizada;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.ordem.Ordem;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.orderbook.OrderBook;

import java.math.BigDecimal;

public final class OrdensUtil {
    private OrdensUtil() {}

    public static OrdemDTO.Response.Ordem paraResponse(Ordem ordem) {
        return new OrdemDTO.Response.Ordem(ordem.getId(), ordem.getInvestidor().getId(),
                ordem.getAtivo().getId(), ordem.getAtivo().getTicker(), ordem.getTipo(), ordem.getQuantidade(),
                ordem.getQuantidadeRestante(), ordem.getPreco(), ordem.getStatus(), ordem.getDataHora());
    }

    public static OrdemAtualizada paraEvento(Ordem ordem, int quantidadeExecutadaAgora, BigDecimal precoExecucao) {
        return new OrdemAtualizada(ordem.getInvestidor().getId(), ordem.getId(), ordem.getAtivo().getId(),
                ordem.getAtivo().getTicker(), ordem.getTipo(), ordem.getStatus(), ordem.getQuantidade(),
                ordem.getQuantidadeRestante(), quantidadeExecutadaAgora, precoExecucao);
    }

    public static OrderBook.Oferta paraOferta(Ordem ordem) {
        return new OrderBook.Oferta(ordem.getId(), ordem.getInvestidor().getId(), ordem.getPreco(),
                ordem.getQuantidade(), ordem.getQuantidadeRestante(), ordem.getSequenciaChegada());
    }
}
