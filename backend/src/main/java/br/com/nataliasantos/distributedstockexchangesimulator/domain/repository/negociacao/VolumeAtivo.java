package br.com.nataliasantos.distributedstockexchangesimulator.domain.repository.negociacao;

import java.math.BigDecimal;

public record VolumeAtivo(Long ativoId, Long quantidade, BigDecimal financeiro, Long negociacoes) {}
