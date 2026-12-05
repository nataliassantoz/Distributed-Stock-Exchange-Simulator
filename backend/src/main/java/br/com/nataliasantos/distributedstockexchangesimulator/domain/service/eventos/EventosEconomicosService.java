package br.com.nataliasantos.distributedstockexchangesimulator.domain.service.eventos;

import br.com.nataliasantos.distributedstockexchangesimulator.api.dto.simulacao.SimulacaoDTO;
import br.com.nataliasantos.distributedstockexchangesimulator.api.utils.ApiResult;
import org.springframework.http.ResponseEntity;

import java.util.List;

public interface EventosEconomicosService {
    ResponseEntity<ApiResult<SimulacaoDTO.Response.Evento>> disparar(SimulacaoDTO.Request.Evento request);

    ResponseEntity<ApiResult<List<SimulacaoDTO.Response.Evento>>> listar();

    ResponseEntity<ApiResult<List<SimulacaoDTO.Response.Referencia>>> consultarReferencias();
}
