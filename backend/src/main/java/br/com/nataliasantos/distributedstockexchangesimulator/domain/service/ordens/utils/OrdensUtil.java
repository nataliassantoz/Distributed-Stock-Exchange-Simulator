package br.com.nataliasantos.distributedstockexchangesimulator.domain.service.ordens.utils;

import br.com.nataliasantos.distributedstockexchangesimulator.api.dto.ordem.OrdemDTO;
import br.com.nataliasantos.distributedstockexchangesimulator.core.enums.EtapaOrdem;
import br.com.nataliasantos.distributedstockexchangesimulator.core.observabilidade.RastroOrdem;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.negociacao.Negociacao;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.mercado.OrdemAtualizada;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.ordem.Ordem;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.orderbook.OrderBook;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

public final class OrdensUtil {
    private OrdensUtil() {}

    public static OrdemDTO.Response.Ordem paraResponse(Ordem ordem) {
        return new OrdemDTO.Response.Ordem(ordem.getId(), ordem.getInvestidor().getId(),
                ordem.getAtivo().getId(), ordem.getAtivo().getTicker(), ordem.getTipo(), ordem.getQuantidade(),
                ordem.getQuantidadeRestante(), ordem.getPreco(), ordem.getStatus(), ordem.getDataHora(),
                ordem.getRastreio());
    }

    public static OrdemAtualizada paraEvento(Ordem ordem, int quantidadeExecutadaAgora, BigDecimal precoExecucao) {
        return new OrdemAtualizada(ordem.getInvestidor().getId(), ordem.getId(), ordem.getAtivo().getId(),
                ordem.getAtivo().getTicker(), ordem.getTipo(), ordem.getStatus(), ordem.getQuantidade(),
                ordem.getQuantidadeRestante(), quantidadeExecutadaAgora, precoExecucao, ordem.getRastreio());
    }

    public static OrdemDTO.Response.Etapa paraEtapa(RastroOrdem.Registro registro) {
        return new OrdemDTO.Response.Etapa(registro.momento(), registro.etapa(), registro.etapa().getDescricao(),
                registro.correlacaoId(), registro.detalhes());
    }

    public static List<OrdemDTO.Response.Etapa> historicoAnterior(Ordem ordem, List<Negociacao> negociacoes,
                                                                  List<RastroOrdem.Registro> registros) {
        var registradas = registros.stream()
                .map(registro -> registro.detalhes().get("negociacaoId"))
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        var primeiroEvento = registros.getFirst().momento();
        var anteriores = negociacoes.stream()
                .filter(negociacao -> !registradas.contains(negociacao.getId()))
                .toList();
        return etapasDoBanco(ordem, anteriores).stream()
                .filter(etapa -> etapa.momento() != null && etapa.momento().isBefore(primeiroEvento))
                .filter(etapa -> etapa.etapa() == EtapaOrdem.ORDER_REGISTERED || etapa.etapa() == EtapaOrdem.TRADE_EXECUTED)
                .toList();
    }

    public static List<OrdemDTO.Response.Etapa> etapasDoBanco(Ordem ordem, List<Negociacao> negociacoes) {
        var etapas = new ArrayList<OrdemDTO.Response.Etapa>();
        etapas.add(etapa(ordem.getDataHora(), EtapaOrdem.ORDER_REGISTERED, RastroOrdem.detalhes(
                "tipo", ordem.getTipo(), "quantidade", ordem.getQuantidade(), "preco", ordem.getPreco())));
        for (var negociacao : negociacoes) {
            var outra = negociacao.getOrdemCompra().getId().equals(ordem.getId())
                    ? negociacao.getOrdemVenda() : negociacao.getOrdemCompra();
            etapas.add(etapa(negociacao.getExecutadaEm(), EtapaOrdem.TRADE_EXECUTED, RastroOrdem.detalhes(
                    "negociacaoId", negociacao.getId(), "quantidade", negociacao.getQuantidade(),
                    "precoExecucao", negociacao.getPrecoExecucao(), "ordemContraparte", outra.getId())));
        }
        var ultimo = negociacoes.isEmpty() ? null : negociacoes.getLast().getExecutadaEm();
        switch (ordem.getStatus()) {
            case EXECUTADA -> etapas.add(etapa(ultimo, EtapaOrdem.ORDER_FILLED,
                    RastroOrdem.detalhes("quantidade", ordem.getQuantidade())));
            case CANCELADA -> etapas.add(etapa(null, EtapaOrdem.ORDER_CANCELLED,
                    RastroOrdem.detalhes("quantidadeCancelada", ordem.getQuantidadeRestante())));
            default -> etapas.add(etapa(ultimo == null ? ordem.getDataHora() : ultimo, EtapaOrdem.ORDER_BOOKED,
                    RastroOrdem.detalhes("quantidadeRestante", ordem.getQuantidadeRestante())));
        }
        return etapas;
    }

    private static OrdemDTO.Response.Etapa etapa(Instant momento, EtapaOrdem etapa, Map<String, Object> detalhes) {
        return new OrdemDTO.Response.Etapa(momento, etapa, etapa.getDescricao(), null, detalhes);
    }

    public static OrderBook.Oferta paraOferta(Ordem ordem) {
        return new OrderBook.Oferta(ordem.getId(), ordem.getInvestidor().getId(), ordem.getPreco(),
                ordem.getQuantidade(), ordem.getQuantidadeRestante(), ordem.getSequenciaChegada());
    }
}
