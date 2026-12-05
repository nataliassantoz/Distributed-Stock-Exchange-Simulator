package br.com.nataliasantos.distributedstockexchangesimulator.domain.service.agentes;

import br.com.nataliasantos.distributedstockexchangesimulator.api.dto.simulacao.SimulacaoDTO;
import br.com.nataliasantos.distributedstockexchangesimulator.api.utils.ApiResult;
import br.com.nataliasantos.distributedstockexchangesimulator.core.enums.PerfilAgente;
import org.springframework.http.ResponseEntity;

import java.util.List;

public interface AgentesService {
    record AgenteAgendado(Long id, PerfilAgente perfil) {}

    ResponseEntity<ApiResult<List<SimulacaoDTO.Response.Agente>>> listar();

    ResponseEntity<ApiResult<SimulacaoDTO.Response.Agente>> iniciar(Long id);

    ResponseEntity<ApiResult<SimulacaoDTO.Response.Agente>> parar(Long id);

    ResponseEntity<ApiResult<List<SimulacaoDTO.Response.Atividade>>> listarAtividades(Long agenteId, Integer limite);

    void prepararAgentes();

    List<AgenteAgendado> agentesEmExecucao();

    void executarRodada(Long agenteId);
}
