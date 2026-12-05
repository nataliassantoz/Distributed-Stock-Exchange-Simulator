package br.com.nataliasantos.distributedstockexchangesimulator;

import br.com.nataliasantos.distributedstockexchangesimulator.core.enums.PerfilAgente;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.ativo.Ativo;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.repository.agente.AgenteRepository;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.repository.agente.AtividadeAgenteRepository;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.repository.ativo.AtivoRepository;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.agentes.AgentesService;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.agentes.impl.AgendadorAgentes;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:agendamento_agentes;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa", "spring.datasource.password=",
        "simulacao.agentes.intervalo.conservador=200ms", "simulacao.agentes.intervalo.agressivo=200ms"
})
class AgendamentoAgentesTest {
    @Autowired AgentesService service;
    @Autowired AgendadorAgentes agendador;
    @Autowired AgenteRepository agentes;
    @Autowired AtivoRepository ativos;
    @Autowired AtividadeAgenteRepository atividades;

    @Test
    void agenteIniciadoOperaSozinhoAteSerParado() throws Exception {
        ativos.save(new Ativo("AUT3", "Ativo autônomo", new BigDecimal("30.00"), 1000));
        long id = agentes.findByPerfil(PerfilAgente.CONSERVADOR).orElseThrow().getId();
        assertFalse(agendador.agendado(id));

        service.iniciar(id);
        assertTrue(agendador.agendado(id));
        long limite = System.currentTimeMillis() + 5_000;
        while (atividades.countByAgenteId(id) == 0 && System.currentTimeMillis() < limite) {
            Thread.sleep(100);
        }
        assertTrue(atividades.countByAgenteId(id) > 0, "O agente não operou de forma autônoma");
        assertTrue(agentes.findById(id).orElseThrow().isExecutando());

        service.parar(id);
        assertFalse(agendador.agendado(id));
        assertFalse(agentes.findById(id).orElseThrow().isExecutando());
    }
}
