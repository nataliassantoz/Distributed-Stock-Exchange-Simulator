package br.com.nataliasantos.distributedstockexchangesimulator.domain.service.mercado;

import java.math.BigDecimal;

public record MercadoAtualizado(Long ativoId, String codigoAtivo, BigDecimal precoAtual) {
    public MercadoAtualizado(Long ativoId) {
        this(ativoId, null, null);
    }
}
