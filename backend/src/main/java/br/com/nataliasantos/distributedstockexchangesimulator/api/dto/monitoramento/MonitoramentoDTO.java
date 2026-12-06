package br.com.nataliasantos.distributedstockexchangesimulator.api.dto.monitoramento;

import java.math.BigDecimal;
import java.time.Instant;

public final class MonitoramentoDTO {
    private MonitoramentoDTO() {}

    public static final class Response {
        private Response() {}

        public record Resumo(Instant geradoEm, long tempoAtivoSegundos, Ordens ordens, Latencia envioDeOrdens,
                             Latencia cancelamentos, Negociacoes negociacoes, TempoReal tempoReal,
                             Recursos recursos, Seguranca seguranca) {}

        public record Seguranca(long acessosNegados, long camposNaoPermitidos, long csrfInvalidos,
                                long loginsRecusados, long loginsBloqueados) {}

        public record Ordens(long recebidas, long aceitas, long duplicadas, long recusadas, long erros,
                             long canceladas, long cancelamentosRecusados) {}

        public record Latencia(long amostras, Double mediaMs, Double p50Ms, Double p95Ms, Double p99Ms,
                               Double maximaMs) {}

        public record Negociacoes(long executadas, BigDecimal volumeFinanceiro) {}

        public record TempoReal(long conexoesAbertas, long investidoresConectados, long mensagensDeOrdens,
                                long mensagensDeMercado) {}

        public record Recursos(long memoriaUsadaMb, long memoriaMaximaMb, int threads, int processadores,
                               Double usoCpuProcesso, Long conexoesBancoAtivas, Long conexoesBancoOciosas,
                               Long conexoesBancoAguardando) {}
    }
}
