package br.com.nataliasantos.distributedstockexchangesimulator.api.dto.simulacao;

import br.com.nataliasantos.distributedstockexchangesimulator.core.enums.AcaoAgente;
import br.com.nataliasantos.distributedstockexchangesimulator.core.enums.PerfilAgente;
import br.com.nataliasantos.distributedstockexchangesimulator.core.enums.ResultadoAtividade;
import br.com.nataliasantos.distributedstockexchangesimulator.core.enums.TipoEventoEconomico;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;

public final class SimulacaoDTO {
    private SimulacaoDTO() {}

    public static final class Request {
        private Request() {}

        public record Evento(
                @NotNull @Positive Long ativo,
                @NotNull @DecimalMin("1") @DecimalMax("50") @Digits(integer = 2, fraction = 2) BigDecimal variacaoPercentual,
                @Size(max = 150) String descricao) {}
    }

    public static final class Response {
        private Response() {}

        public record Agente(Long id, Long investidor, String nome, PerfilAgente perfil, String estrategia,
                             boolean executando, long intervaloSegundos, BigDecimal saldoCaixa,
                             BigDecimal saldoDisponivel, int ordensAbertas, long operacoes,
                             Instant ultimaAtividadeEm) {}

        public record Atividade(Long id, Long agente, String nomeAgente, PerfilAgente perfil, Long ativo,
                                String codigoAtivo, AcaoAgente acao, Integer quantidade, BigDecimal preco,
                                ResultadoAtividade resultado, Long ordem, String motivo, Instant criadaEm) {}

        public record Evento(Long id, Long ativo, String codigoAtivo, TipoEventoEconomico tipo,
                             BigDecimal variacaoPercentual, String descricao, BigDecimal precoReferenciaAnterior,
                             BigDecimal precoReferencia, BigDecimal precoAtual, Instant disparadoEm) {}

        public record Referencia(Long ativo, String codigoAtivo, String nome, BigDecimal precoAtual,
                                 BigDecimal precoReferencia, BigDecimal diferencaPercentual) {}
    }
}
