package br.com.nataliasantos.distributedstockexchangesimulator.domain.service.agentes.estrategia;

import br.com.nataliasantos.distributedstockexchangesimulator.core.enums.TipoOrdem;

import java.math.BigDecimal;
import java.util.List;

public record CenarioMercado(Long ativoId, String codigoAtivo, BigDecimal precoAtual, BigDecimal precoReferencia,
                             BigDecimal melhorCompra, BigDecimal melhorVenda, List<BigDecimal> ultimosPrecos,
                             BigDecimal saldoDisponivel, int acoesDisponiveis, List<OrdemAberta> ordensAbertas) {
    public CenarioMercado {
        ultimosPrecos = List.copyOf(ultimosPrecos);
        ordensAbertas = List.copyOf(ordensAbertas);
    }

    public record OrdemAberta(Long id, TipoOrdem tipo, BigDecimal preco, int quantidadeRestante) {}
}
