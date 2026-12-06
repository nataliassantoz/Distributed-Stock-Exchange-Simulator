package br.com.nataliasantos.distributedstockexchangesimulator.api.dto.investidor;

import java.math.BigDecimal;
import java.time.Instant;

public final class InvestidorDTO {
    private InvestidorDTO() {}

    public static final class Response {
        private Response() {}

        public record Investidor(Long idUsuario, String nome, Instant dataHoraConexao, long quantidadeSessoes) {}

        public record Ativo(Long id, String codigo, String nome, BigDecimal precoAtual, Integer quantidade,
                            Integer quantidadeReservada, BigDecimal precoMedio, BigDecimal custoTotal,
                            BigDecimal valorAtual, BigDecimal resultado, BigDecimal resultadoPercentual) {}

        public record Saldo(BigDecimal saldoCaixa, BigDecimal saldoReservado, BigDecimal saldoDisponivel) {}
    }
}
