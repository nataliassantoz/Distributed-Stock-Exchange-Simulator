package br.com.nataliasantos.distributedstockexchangesimulator.api.controller.monitoramento;

import br.com.nataliasantos.distributedstockexchangesimulator.api.dto.monitoramento.MonitoramentoDTO;
import br.com.nataliasantos.distributedstockexchangesimulator.api.utils.ApiResult;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.monitoramento.MonitoramentoService;
import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/monitoramento")
@RequiredArgsConstructor
public class MonitoramentoController {
    private final MonitoramentoService service;

    @GetMapping
    @Operation(summary = "Resume as métricas de processamento, tempo real e recursos do servidor")
    public ResponseEntity<ApiResult<MonitoramentoDTO.Response.Resumo>> resumo() {
        return service.resumo();
    }
}
