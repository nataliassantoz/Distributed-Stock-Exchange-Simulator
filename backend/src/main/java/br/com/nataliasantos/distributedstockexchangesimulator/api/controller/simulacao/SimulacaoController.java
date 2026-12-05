package br.com.nataliasantos.distributedstockexchangesimulator.api.controller.simulacao;

import br.com.nataliasantos.distributedstockexchangesimulator.api.dto.simulacao.SimulacaoDTO;
import br.com.nataliasantos.distributedstockexchangesimulator.api.utils.ApiResult;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.agentes.AgentesService;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.eventos.EventosEconomicosService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/simulacao")
@RequiredArgsConstructor
public class SimulacaoController {
    private final AgentesService agentes;
    private final EventosEconomicosService eventos;

    @GetMapping("/agentes")
    @Operation(summary = "Lista os agentes automatizados, suas estratégias e situação")
    public ResponseEntity<ApiResult<List<SimulacaoDTO.Response.Agente>>> listarAgentes() {
        return agentes.listar();
    }

    @PostMapping("/agentes/{id}/iniciar")
    @Operation(summary = "Inicia a execução autônoma de um agente")
    public ResponseEntity<ApiResult<SimulacaoDTO.Response.Agente>> iniciar(@PathVariable @Positive Long id) {
        return agentes.iniciar(id);
    }

    @PostMapping("/agentes/{id}/parar")
    @Operation(summary = "Interrompe a execução de um agente")
    public ResponseEntity<ApiResult<SimulacaoDTO.Response.Agente>> parar(@PathVariable @Positive Long id) {
        return agentes.parar(id);
    }

    @GetMapping("/atividades")
    @Operation(summary = "Lista as ações mais recentes dos agentes")
    public ResponseEntity<ApiResult<List<SimulacaoDTO.Response.Atividade>>> listarAtividades(
            @RequestParam(required = false) @Positive Long agente, @RequestParam(required = false) Integer limite) {
        return agentes.listarAtividades(agente, limite);
    }

    @PostMapping("/eventos")
    @Operation(summary = "Dispara um evento econômico de queda de preço em um ativo")
    public ResponseEntity<ApiResult<SimulacaoDTO.Response.Evento>> disparar(
            @Valid @RequestBody SimulacaoDTO.Request.Evento request) {
        return eventos.disparar(request);
    }

    @GetMapping("/eventos")
    @Operation(summary = "Lista os eventos econômicos disparados")
    public ResponseEntity<ApiResult<List<SimulacaoDTO.Response.Evento>>> listarEventos() {
        return eventos.listar();
    }

    @GetMapping("/referencias")
    @Operation(summary = "Consulta o preço atual e o preço de referência usado pelos agentes em cada ativo")
    public ResponseEntity<ApiResult<List<SimulacaoDTO.Response.Referencia>>> consultarReferencias() {
        return eventos.consultarReferencias();
    }
}
