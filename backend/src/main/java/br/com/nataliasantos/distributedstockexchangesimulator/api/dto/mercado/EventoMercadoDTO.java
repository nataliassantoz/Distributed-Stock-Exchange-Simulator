package br.com.nataliasantos.distributedstockexchangesimulator.api.dto.mercado;

import br.com.nataliasantos.distributedstockexchangesimulator.core.enums.StatusOrdem;
import br.com.nataliasantos.distributedstockexchangesimulator.core.enums.TipoOrdem;

import java.math.BigDecimal;
import java.time.Instant;

public final class EventoMercadoDTO {
    private EventoMercadoDTO() {}

    public record MercadoAtualizado(String tipo, long sequencia, Long ativoId, String codigoAtivo,
                                    BigDecimal precoAtual, Instant emitidoEm) {}

    public record OrdemAtualizada(String tipo, Long ordemId, Long ativoId, String codigoAtivo, TipoOrdem lado,
                                  StatusOrdem status, int quantidade, int quantidadeRestante,
                                  int quantidadeExecutadaAgora, BigDecimal precoExecucao, Instant emitidoEm) {}

    public record InvestidoresConectados(String tipo, long quantidade) {}

    public record OrdemRecusada(String tipo, Long ativoId, TipoOrdem lado, BigDecimal quantidade, BigDecimal preco,
                                int status, String motivo, String rastreio, Instant emitidoEm) {}

    public record SalaMercado(String tipo, String evento, Long investidorId, String nome, String motivo,
                              long presentes, Instant emitidoEm) {}

    public record EventoEconomico(String tipo, Long eventoId, Long ativoId, String codigoAtivo,
                                  BigDecimal variacaoPercentual, String descricao, BigDecimal precoReferenciaAnterior,
                                  BigDecimal precoReferencia, Instant emitidoEm) {}
}
