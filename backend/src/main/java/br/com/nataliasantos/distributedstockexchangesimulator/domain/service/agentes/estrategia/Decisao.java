package br.com.nataliasantos.distributedstockexchangesimulator.domain.service.agentes.estrategia;

import br.com.nataliasantos.distributedstockexchangesimulator.core.enums.TipoOrdem;

import java.math.BigDecimal;

public sealed interface Decisao {
    String motivo();

    record Enviar(TipoOrdem tipo, int quantidade, BigDecimal preco, String motivo) implements Decisao {}

    record Cancelar(Long ordemId, String motivo) implements Decisao {}
}
