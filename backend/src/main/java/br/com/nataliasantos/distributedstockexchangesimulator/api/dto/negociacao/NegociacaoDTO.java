package br.com.nataliasantos.distributedstockexchangesimulator.api.dto.negociacao;

import br.com.nataliasantos.distributedstockexchangesimulator.core.enums.TipoOrdem;

import java.math.BigDecimal;
import java.time.Instant;

public final class NegociacaoDTO {
    private NegociacaoDTO() {}

    public static final class Response {
        private Response() {}

        public record Negociacao(Long id, Long ativo, String codigoAtivo, int quantidade, BigDecimal preco,
                                 Instant executadaEm) {}

        public record DoInvestidor(Long id, Long ativo, String codigoAtivo, TipoOrdem lado, Long ordem,
                                   int quantidade, BigDecimal preco, BigDecimal valor, Instant executadaEm) {}
    }
}
