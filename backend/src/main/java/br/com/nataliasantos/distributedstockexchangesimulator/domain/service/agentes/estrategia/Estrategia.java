package br.com.nataliasantos.distributedstockexchangesimulator.domain.service.agentes.estrategia;

import br.com.nataliasantos.distributedstockexchangesimulator.core.enums.PerfilAgente;

import java.util.List;
import java.util.random.RandomGenerator;

public interface Estrategia {
    PerfilAgente perfil();

    List<Decisao> decidir(CenarioMercado cenario, RandomGenerator aleatorio);
}
