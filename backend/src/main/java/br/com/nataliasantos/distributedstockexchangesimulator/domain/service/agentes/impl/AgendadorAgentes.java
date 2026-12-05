package br.com.nataliasantos.distributedstockexchangesimulator.domain.service.agentes.impl;

import br.com.nataliasantos.distributedstockexchangesimulator.core.enums.PerfilAgente;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.agentes.AgentesService;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.agentes.ExecucaoAgenteAlterada;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.agentes.ParametrosAgentes;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

@Slf4j
@Component
@RequiredArgsConstructor
public class AgendadorAgentes {
    private final AgentesService service;
    private final ParametrosAgentes parametros;
    private final ScheduledExecutorService executor = Executors.newScheduledThreadPool(2,
            Thread.ofPlatform().name("agente-", 1).daemon().factory());
    private final ConcurrentMap<Long, ScheduledFuture<?>> tarefas = new ConcurrentHashMap<>();

    @EventListener(ApplicationReadyEvent.class)
    public void retomar() {
        service.prepararAgentes();
        service.agentesEmExecucao().forEach(agente -> agendar(agente.id(), agente.perfil()));
    }

    @TransactionalEventListener
    public void alterar(ExecucaoAgenteAlterada evento) {
        if (evento.executando()) {
            agendar(evento.agenteId(), evento.perfil());
        } else {
            var tarefa = tarefas.remove(evento.agenteId());
            if (tarefa != null) tarefa.cancel(false);
        }
    }

    public boolean agendado(Long agenteId) {
        return tarefas.containsKey(agenteId);
    }

    private void agendar(Long agenteId, PerfilAgente perfil) {
        long intervalo = parametros.intervalo(perfil).toMillis();
        tarefas.computeIfAbsent(agenteId, id -> executor.scheduleWithFixedDelay(() -> rodar(id), intervalo, intervalo,
                TimeUnit.MILLISECONDS));
    }

    private void rodar(Long agenteId) {
        try {
            service.executarRodada(agenteId);
        } catch (RuntimeException erro) {
            log.warn("Falha na rodada do agente {}", agenteId, erro);
        }
    }

    @PreDestroy
    public void encerrar() {
        executor.shutdownNow();
    }
}
