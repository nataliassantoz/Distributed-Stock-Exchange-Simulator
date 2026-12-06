package br.com.nataliasantos.distributedstockexchangesimulator.core.seguranca;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

@Component
public class ProtecaoLogin {
    private static final int LIMITE_REGISTROS = 10_000;

    private final int maximoTentativas;
    private final Duration janela;
    private final Duration bloqueio;
    private final Clock relogio;
    private final ConcurrentMap<String, Tentativas> tentativas = new ConcurrentHashMap<>();

    @Autowired
    public ProtecaoLogin(@Value("${seguranca.login.maximo-tentativas:5}") int maximoTentativas,
                         @Value("${seguranca.login.janela:15m}") Duration janela,
                         @Value("${seguranca.login.bloqueio:5m}") Duration bloqueio) {
        this(maximoTentativas, janela, bloqueio, Clock.systemUTC());
    }

    ProtecaoLogin(int maximoTentativas, Duration janela, Duration bloqueio, Clock relogio) {
        this.maximoTentativas = maximoTentativas;
        this.janela = janela;
        this.bloqueio = bloqueio;
        this.relogio = relogio;
    }

    private record Tentativas(int falhas, Instant inicio, Instant bloqueadoAte) {}

    public record Falha(int falhas, boolean bloqueou) {}

    public Optional<Duration> bloqueioRestante(String email) {
        var registro = tentativas.get(email);
        var agora = relogio.instant();
        if (registro == null || registro.bloqueadoAte() == null || !registro.bloqueadoAte().isAfter(agora)) {
            return Optional.empty();
        }
        return Optional.of(Duration.between(agora, registro.bloqueadoAte()));
    }

    public Falha registrarFalha(String email) {
        var agora = relogio.instant();
        if (tentativas.size() > LIMITE_REGISTROS) {
            tentativas.values().removeIf(registro -> expirado(registro, agora));
        }
        var atualizado = tentativas.compute(email, (chave, registro) -> {
            if (registro == null || expirado(registro, agora)) {
                registro = new Tentativas(0, agora, null);
            }
            int falhas = registro.falhas() + 1;
            var bloqueadoAte = falhas >= maximoTentativas ? agora.plus(bloqueio) : registro.bloqueadoAte();
            return new Tentativas(falhas >= maximoTentativas ? 0 : falhas, registro.inicio(), bloqueadoAte);
        });
        boolean bloqueou = atualizado.falhas() == 0 && atualizado.bloqueadoAte() != null
                && atualizado.bloqueadoAte().isAfter(agora);
        return new Falha(bloqueou ? maximoTentativas : atualizado.falhas(), bloqueou);
    }

    public void limpar(String email) {
        tentativas.remove(email);
    }

    private boolean expirado(Tentativas registro, Instant agora) {
        boolean semBloqueio = registro.bloqueadoAte() == null || !registro.bloqueadoAte().isAfter(agora);
        return semBloqueio && registro.inicio().plus(janela).isBefore(agora);
    }
}
