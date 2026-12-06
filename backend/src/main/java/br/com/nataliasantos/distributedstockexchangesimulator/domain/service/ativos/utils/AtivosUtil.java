package br.com.nataliasantos.distributedstockexchangesimulator.domain.service.ativos.utils;

import br.com.nataliasantos.distributedstockexchangesimulator.api.dto.ativo.AtivoDTO;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.ativo.Ativo;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.repository.negociacao.VolumeAtivo;

import java.math.BigDecimal;
import java.math.RoundingMode;

public final class AtivosUtil {
    private static final BigDecimal CEM = BigDecimal.valueOf(100);

    private AtivosUtil() {}

    public static String normalizarFiltro(String filtro) {
        return filtro == null ? "" : filtro.strip();
    }

    public static AtivoDTO.Response.Ativo paraResponse(Ativo ativo, VolumeAtivo volume) {
        var variacao = ativo.getPrecoAtual().subtract(ativo.getPrecoInicial()).multiply(CEM)
                .divide(ativo.getPrecoInicial(), 2, RoundingMode.HALF_UP);
        if (volume == null) {
            return new AtivoDTO.Response.Ativo(ativo.getId(), ativo.getTicker(), ativo.getNome(), ativo.getPrecoAtual(),
                    variacao, 0, BigDecimal.ZERO.setScale(2), 0);
        }
        return new AtivoDTO.Response.Ativo(ativo.getId(), ativo.getTicker(), ativo.getNome(), ativo.getPrecoAtual(),
                variacao, volume.quantidade(), volume.financeiro().setScale(2, RoundingMode.HALF_UP), volume.negociacoes());
    }
}
