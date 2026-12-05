package br.com.nataliasantos.distributedstockexchangesimulator.domain.service.agentes;

import br.com.nataliasantos.distributedstockexchangesimulator.core.enums.PerfilAgente;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Duration;

@Component
public class ParametrosAgentes {
    @Value("${simulacao.agentes.intervalo.conservador:8s}")
    private Duration intervaloConservador;

    @Value("${simulacao.agentes.intervalo.agressivo:4s}")
    private Duration intervaloAgressivo;

    @Value("${simulacao.agentes.capital-inicial:10000.00}")
    private BigDecimal capitalInicial;

    @Value("${simulacao.agentes.acoes-iniciais:200}")
    private int acoesIniciais;

    public Duration intervalo(PerfilAgente perfil) {
        return perfil == PerfilAgente.CONSERVADOR ? intervaloConservador : intervaloAgressivo;
    }

    public BigDecimal capitalInicial() {
        return capitalInicial;
    }

    public int acoesIniciais() {
        return acoesIniciais;
    }
}
