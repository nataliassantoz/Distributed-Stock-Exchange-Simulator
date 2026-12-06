package br.com.nataliasantos.distributedstockexchangesimulator.api.dto.ordem;

import br.com.nataliasantos.distributedstockexchangesimulator.core.enums.EtapaOrdem;
import br.com.nataliasantos.distributedstockexchangesimulator.core.enums.TipoOrdem;
import br.com.nataliasantos.distributedstockexchangesimulator.core.enums.StatusOrdem;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;

public final class OrdemDTO {
    private OrdemDTO() {}

    public static final class Request {
        private Request() {}

        public record Cadastro(
                @NotNull @Positive Long ativo,
                @NotNull TipoOrdem tipo,
                @NotNull @Positive @Digits(integer = 10, fraction = 0)
                @DecimalMax("2147483647") BigDecimal quantidade,
                @NotNull @DecimalMin("0.01") @Digits(integer = 17, fraction = 2) BigDecimal preco) {}
    }

    public static final class Response {
        private Response() {}

        public record Ordem(Long id, Long investidor, Long ativo, String codigoAtivo, TipoOrdem tipo,
                            Integer quantidade, Integer quantidadeRestante, BigDecimal preco,
                            StatusOrdem status, Instant dataHora, String rastreio) {}

        public record Rastreamento(Long ordemId, String rastreio, String codigoAtivo, TipoOrdem tipo,
                                   StatusOrdem status, String origem, List<Etapa> etapas) {}

        public record Etapa(Instant momento, EtapaOrdem etapa, String descricao, String correlacaoId,
                            Map<String, Object> detalhes) {}
    }
}
