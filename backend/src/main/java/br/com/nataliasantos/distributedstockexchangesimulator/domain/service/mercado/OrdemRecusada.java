package br.com.nataliasantos.distributedstockexchangesimulator.domain.service.mercado;

import br.com.nataliasantos.distributedstockexchangesimulator.core.enums.TipoOrdem;

import java.math.BigDecimal;

public record OrdemRecusada(Long investidorId, Long ativoId, TipoOrdem tipo, BigDecimal quantidade, BigDecimal preco,
                            int status, String motivo, String rastreio) {
}
