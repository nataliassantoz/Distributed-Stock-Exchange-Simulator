package br.com.nataliasantos.distributedstockexchangesimulator.domain.service.conexoes;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;

@Component
public class ParametrosConexoes {
    @Value("${mercado.tempo-real.heartbeat.intervalo:10s}")
    private Duration intervaloHeartbeat;

    @Value("${mercado.tempo-real.heartbeat.tolerancia:30s}")
    private Duration toleranciaHeartbeat;

    public Duration intervaloHeartbeat() {
        return intervaloHeartbeat;
    }

    public Duration toleranciaHeartbeat() {
        return toleranciaHeartbeat;
    }
}
