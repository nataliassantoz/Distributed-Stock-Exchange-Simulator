package br.com.nataliasantos.distributedstockexchangesimulator.api.dto.sala;

import java.time.Instant;
import java.util.List;

public final class SalaDTO {
    private SalaDTO() {}

    public static final class Response {
        private Response() {}

        public record Participante(Long investidorId, String nome, Instant entrouEm) {}

        public record Sala(boolean presente, long quantidade, List<Participante> participantes) {}
    }
}
