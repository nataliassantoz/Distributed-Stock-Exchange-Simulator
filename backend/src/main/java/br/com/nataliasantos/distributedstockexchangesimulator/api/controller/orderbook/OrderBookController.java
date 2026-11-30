package br.com.nataliasantos.distributedstockexchangesimulator.api.controller.orderbook;

import br.com.nataliasantos.distributedstockexchangesimulator.api.dto.orderbook.OrderBookDTO;
import br.com.nataliasantos.distributedstockexchangesimulator.api.utils.ApiResult;
import br.com.nataliasantos.distributedstockexchangesimulator.api.utils.ApiResultUtil;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.orderbook.OrderBookService;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.orderbook.utils.OrderBookUtil;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/ativos/{ativoId}/livro-ofertas")
@RequiredArgsConstructor
public class OrderBookController {
    private final OrderBookService service;
    private final ApiResultUtil<OrderBookDTO> resultUtil;

    @GetMapping
    @Operation(summary = "Consulta as ofertas abertas por ordem de prioridade")
    public ResponseEntity<ApiResult<OrderBookDTO>> consultar(@PathVariable @Positive Long ativoId) {
        return resultUtil.resultSucesso(HttpStatus.OK, OrderBookUtil.paraResponse(service.consultar(ativoId)));
    }
}
