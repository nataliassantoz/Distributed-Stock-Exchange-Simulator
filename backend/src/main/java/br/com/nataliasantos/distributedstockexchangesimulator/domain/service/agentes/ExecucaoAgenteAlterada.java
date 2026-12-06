package br.com.nataliasantos.distributedstockexchangesimulator.domain.service.agentes;

import br.com.nataliasantos.distributedstockexchangesimulator.core.enums.PerfilAgente;

public record ExecucaoAgenteAlterada(Long agenteId, PerfilAgente perfil, boolean executando) {}
