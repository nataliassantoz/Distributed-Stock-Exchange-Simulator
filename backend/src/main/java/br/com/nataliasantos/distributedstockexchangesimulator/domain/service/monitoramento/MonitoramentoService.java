package br.com.nataliasantos.distributedstockexchangesimulator.domain.service.monitoramento;

import br.com.nataliasantos.distributedstockexchangesimulator.api.dto.monitoramento.MonitoramentoDTO;
import br.com.nataliasantos.distributedstockexchangesimulator.api.utils.ApiResult;
import org.springframework.http.ResponseEntity;

public interface MonitoramentoService {
    ResponseEntity<ApiResult<MonitoramentoDTO.Response.Resumo>> resumo();
}
