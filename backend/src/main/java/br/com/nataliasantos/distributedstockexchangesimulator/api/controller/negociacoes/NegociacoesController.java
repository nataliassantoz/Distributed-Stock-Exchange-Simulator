package br.com.nataliasantos.distributedstockexchangesimulator.api.controller.negociacoes;

import br.com.nataliasantos.distributedstockexchangesimulator.api.dto.negociacao.NegociacaoDTO;
import br.com.nataliasantos.distributedstockexchangesimulator.api.utils.ApiResult;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.negociacoes.NegociacoesService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/ativos/{ativoId}/negociacoes")
@RequiredArgsConstructor
public class NegociacoesController {
    private final NegociacoesService service;

    @GetMapping
    @Operation(summary = "Consulta as negociações mais recentes do ativo")
    public ResponseEntity<ApiResult<List<NegociacaoDTO.Response.Negociacao>>> consultar(
            @PathVariable @Positive Long ativoId) {
        return service.consultarDoAtivo(ativoId);
    }
}
