package br.com.nataliasantos.distributedstockexchangesimulator.domain.service.mercado;

import br.com.nataliasantos.distributedstockexchangesimulator.core.enums.StatusOrdem;
import br.com.nataliasantos.distributedstockexchangesimulator.core.enums.TipoOrdem;

import java.math.BigDecimal;

public record OrdemAtualizada(Long investidorId, Long ordemId, Long ativoId, String codigoAtivo, TipoOrdem tipo,
                              StatusOrdem status, int quantidade, int quantidadeRestante,
                              int quantidadeExecutadaAgora, BigDecimal precoExecucao, String rastreio) {
}
