package br.com.nataliasantos.distributedstockexchangesimulator.domain.service.investidores.utils;

import br.com.nataliasantos.distributedstockexchangesimulator.api.dto.investidor.InvestidorDTO;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.carteira.Posicao;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.session.Session;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.usuario.Usuario;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

public final class InvestidoresUtil {
    private static final BigDecimal CEM = BigDecimal.valueOf(100);

    private InvestidoresUtil() {}

    public static InvestidorDTO.Response.Investidor paraResponse(Usuario usuario, List<Session> sessoes) {
        var conexao = sessoes.stream().map(Session::dataHoraConexao).min(java.time.Instant::compareTo).orElseThrow();
        return new InvestidorDTO.Response.Investidor(usuario.getId(), usuario.getNome(), conexao, sessoes.size());
    }

    public static InvestidorDTO.Response.Ativo paraResponse(Posicao posicao) {
        var ativo = posicao.getAtivo();
        var quantidade = BigDecimal.valueOf(posicao.getQuantidade());
        var valorAtual = ativo.getPrecoAtual().multiply(quantidade).setScale(2, RoundingMode.HALF_UP);
        if (posicao.getPrecoMedio() == null || posicao.getQuantidade() == 0) {
            return new InvestidorDTO.Response.Ativo(ativo.getId(), ativo.getTicker(), ativo.getNome(),
                    ativo.getPrecoAtual(), posicao.getQuantidade(), posicao.getQuantidadeReservada(),
                    null, null, valorAtual, null, null);
        }
        var custoTotal = posicao.getPrecoMedio().multiply(quantidade).setScale(2, RoundingMode.HALF_UP);
        var resultado = valorAtual.subtract(custoTotal);
        var percentual = resultado.multiply(CEM).divide(custoTotal, 2, RoundingMode.HALF_UP);
        return new InvestidorDTO.Response.Ativo(ativo.getId(), ativo.getTicker(), ativo.getNome(),
                ativo.getPrecoAtual(), posicao.getQuantidade(), posicao.getQuantidadeReservada(),
                posicao.getPrecoMedio().setScale(2, RoundingMode.HALF_UP), custoTotal, valorAtual, resultado, percentual);
    }

    public static InvestidorDTO.Response.Saldo paraSaldo(Usuario usuario) {
        return new InvestidorDTO.Response.Saldo(usuario.getSaldoCaixa(), usuario.getSaldoReservado(),
                usuario.getSaldoCaixa().subtract(usuario.getSaldoReservado()));
    }
}
