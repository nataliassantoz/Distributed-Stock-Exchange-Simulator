package br.com.nataliasantos.distributedstockexchangesimulator.domain.service.negociacoes.utils;

import br.com.nataliasantos.distributedstockexchangesimulator.api.dto.negociacao.NegociacaoDTO;
import br.com.nataliasantos.distributedstockexchangesimulator.core.enums.TipoOrdem;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.negociacao.Negociacao;

import java.math.BigDecimal;

public final class NegociacoesUtil {
    private NegociacoesUtil() {}

    public static NegociacaoDTO.Response.Negociacao paraResponse(Negociacao negociacao) {
        var ativo = negociacao.getOrdemCompra().getAtivo();
        return new NegociacaoDTO.Response.Negociacao(negociacao.getId(), ativo.getId(), ativo.getTicker(),
                negociacao.getQuantidade(), negociacao.getPrecoExecucao(), negociacao.getExecutadaEm());
    }

    public static NegociacaoDTO.Response.DoInvestidor paraInvestidor(Negociacao negociacao, Long investidorId) {
        var compra = negociacao.getOrdemCompra();
        var comprou = compra.getInvestidor().getId().equals(investidorId);
        var ordem = comprou ? compra : negociacao.getOrdemVenda();
        var ativo = compra.getAtivo();
        var valor = negociacao.getPrecoExecucao().multiply(BigDecimal.valueOf(negociacao.getQuantidade()));
        return new NegociacaoDTO.Response.DoInvestidor(negociacao.getId(), ativo.getId(), ativo.getTicker(),
                comprou ? TipoOrdem.COMPRA : TipoOrdem.VENDA, ordem.getId(), negociacao.getQuantidade(),
                negociacao.getPrecoExecucao(), valor, negociacao.getExecutadaEm());
    }
}
