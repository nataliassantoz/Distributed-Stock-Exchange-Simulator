package br.com.nataliasantos.distributedstockexchangesimulator.domain.service.mercado;

import java.math.BigDecimal;

public record EventoEconomicoDisparado(Long eventoId, Long ativoId, String codigoAtivo, BigDecimal variacaoPercentual,
                                       String descricao, BigDecimal precoReferenciaAnterior, BigDecimal precoReferencia) {}
