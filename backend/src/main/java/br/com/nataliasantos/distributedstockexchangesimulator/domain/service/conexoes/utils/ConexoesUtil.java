package br.com.nataliasantos.distributedstockexchangesimulator.domain.service.conexoes.utils;

import br.com.nataliasantos.distributedstockexchangesimulator.api.dto.conexao.ConexaoDTO;
import br.com.nataliasantos.distributedstockexchangesimulator.core.enums.MotivoDesconexao;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.conexao.ConexaoCliente;

import java.util.Objects;

public final class ConexoesUtil {
    private ConexoesUtil() {}

    public static ConexaoDTO.Response.Conexao paraResponse(ConexaoCliente conexao, String sessaoAtual) {
        var motivo = conexao.getMotivo();
        return new ConexaoDTO.Response.Conexao(conexao.getId(), conexao.getConectadaEm(), conexao.getDesconectadaEm(),
                conexao.isAtiva(), motivo, motivo == null ? null : motivo.getDescricao(),
                conexao.getCodigoFechamento(), conexao.duracao().toSeconds(),
                sessaoAtual != null && Objects.equals(sessaoAtual, conexao.getSessaoId()));
    }

    public static MotivoDesconexao motivo(int codigoFechamento) {
        return switch (codigoFechamento) {
            case 1000, 1001 -> MotivoDesconexao.ENCERRADA_PELO_CLIENTE;
            case 1008 -> MotivoDesconexao.SESSAO_INVALIDA;
            case 1011 -> MotivoDesconexao.ERRO;
            default -> MotivoDesconexao.QUEDA_DE_REDE;
        };
    }
}
