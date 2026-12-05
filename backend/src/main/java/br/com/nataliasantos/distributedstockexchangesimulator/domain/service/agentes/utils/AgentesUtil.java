package br.com.nataliasantos.distributedstockexchangesimulator.domain.service.agentes.utils;

import br.com.nataliasantos.distributedstockexchangesimulator.api.dto.ordem.OrdemDTO;
import br.com.nataliasantos.distributedstockexchangesimulator.api.dto.simulacao.SimulacaoDTO;
import br.com.nataliasantos.distributedstockexchangesimulator.core.enums.ResultadoAtividade;
import br.com.nataliasantos.distributedstockexchangesimulator.core.enums.StatusOrdem;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.agente.Agente;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.agente.AtividadeAgente;

import java.time.Instant;

public final class AgentesUtil {
    private AgentesUtil() {}

    public static SimulacaoDTO.Response.Agente paraResponse(Agente agente, long intervaloSegundos, int ordensAbertas,
                                                           long operacoes, Instant ultimaAtividadeEm) {
        var usuario = agente.getUsuario();
        return new SimulacaoDTO.Response.Agente(agente.getId(), usuario.getId(), usuario.getNome(), agente.getPerfil(),
                agente.getPerfil().getEstrategia(), agente.isExecutando(), intervaloSegundos, usuario.getSaldoCaixa(),
                usuario.getSaldoCaixa().subtract(usuario.getSaldoReservado()), ordensAbertas, operacoes,
                ultimaAtividadeEm);
    }

    public static SimulacaoDTO.Response.Atividade paraResponse(AtividadeAgente atividade) {
        var agente = atividade.getAgente();
        var ativo = atividade.getAtivo();
        return new SimulacaoDTO.Response.Atividade(atividade.getId(), agente.getId(), agente.getPerfil().getNome(),
                agente.getPerfil(), ativo.getId(), ativo.getTicker(), atividade.getAcao(), atividade.getQuantidade(),
                atividade.getPreco(), atividade.getResultado(), atividade.getOrdemId(), atividade.getMotivo(),
                atividade.getCriadaEm());
    }

    public static ResultadoAtividade resultado(OrdemDTO.Response.Ordem ordem) {
        if (ordem.status() == StatusOrdem.EXECUTADA) return ResultadoAtividade.EXECUTADA;
        if (ordem.status() == StatusOrdem.CANCELADA) return ResultadoAtividade.CANCELADA;
        return ordem.quantidadeRestante() < ordem.quantidade() ? ResultadoAtividade.PARCIAL : ResultadoAtividade.PENDENTE;
    }
}
