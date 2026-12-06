package br.com.nataliasantos.distributedstockexchangesimulator.domain.service.eventos.utils;

import br.com.nataliasantos.distributedstockexchangesimulator.api.dto.simulacao.SimulacaoDTO;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.ativo.Ativo;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.evento.EventoEconomico;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.agentes.estrategia.Precos;

import java.math.BigDecimal;
import java.math.RoundingMode;

public final class EventosEconomicosUtil {
    private EventosEconomicosUtil() {}

    public static SimulacaoDTO.Response.Evento paraResponse(EventoEconomico evento) {
        var ativo = evento.getAtivo();
        return new SimulacaoDTO.Response.Evento(evento.getId(), ativo.getId(), ativo.getTicker(), evento.getTipo(),
                evento.getVariacaoPercentual(), evento.getDescricao(), evento.getPrecoReferenciaAnterior(),
                evento.getPrecoReferencia(), ativo.getPrecoAtual(), evento.getDisparadoEm());
    }

    public static SimulacaoDTO.Response.Referencia paraReferencia(Ativo ativo, BigDecimal referencia) {
        var diferenca = Precos.variacao(referencia, ativo.getPrecoAtual()).movePointRight(2)
                .setScale(2, RoundingMode.HALF_UP);
        return new SimulacaoDTO.Response.Referencia(ativo.getId(), ativo.getTicker(), ativo.getNome(),
                ativo.getPrecoAtual(), referencia, diferenca);
    }
}
