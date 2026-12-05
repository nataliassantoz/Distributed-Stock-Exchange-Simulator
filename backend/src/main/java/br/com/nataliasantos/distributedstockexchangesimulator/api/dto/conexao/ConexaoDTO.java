package br.com.nataliasantos.distributedstockexchangesimulator.api.dto.conexao;

import br.com.nataliasantos.distributedstockexchangesimulator.api.dto.investidor.InvestidorDTO;
import br.com.nataliasantos.distributedstockexchangesimulator.api.dto.negociacao.NegociacaoDTO;
import br.com.nataliasantos.distributedstockexchangesimulator.api.dto.ordem.OrdemDTO;
import br.com.nataliasantos.distributedstockexchangesimulator.core.enums.MotivoDesconexao;

import java.time.Instant;
import java.util.List;

public final class ConexaoDTO {
    private ConexaoDTO() {}

    public static final class Response {
        private Response() {}

        public record Conexao(Long id, Instant conectadaEm, Instant desconectadaEm, boolean ativa,
                              MotivoDesconexao motivo, String descricaoMotivo, Integer codigoFechamento,
                              long duracaoSegundos, boolean sessaoAtual) {}

        public record Recuperacao(Long investidor, String nome, InvestidorDTO.Response.Saldo saldo,
                                  List<InvestidorDTO.Response.Ativo> carteira,
                                  List<OrdemDTO.Response.Ordem> ordensPendentes,
                                  Conexao ultimaDesconexao,
                                  List<NegociacaoDTO.Response.DoInvestidor> negociacoesDesdeDesconexao,
                                  Instant recuperadoEm) {}
    }
}
