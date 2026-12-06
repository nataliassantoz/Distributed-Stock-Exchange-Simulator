package br.com.nataliasantos.distributedstockexchangesimulator.api.controller.ordens;

import br.com.nataliasantos.distributedstockexchangesimulator.api.dto.ordem.OrdemDTO;
import br.com.nataliasantos.distributedstockexchangesimulator.api.utils.ApiResult;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.ordens.OrdensService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.security.Principal;
import java.util.List;

@RestController
@RequestMapping("/ordens")
@RequiredArgsConstructor
public class OrdensController {
    private final OrdensService service;

    @PostMapping
    @Operation(summary = "Registra uma ordem pendente de compra ou venda")
    public ResponseEntity<ApiResult<OrdemDTO.Response.Ordem>> registrar(
            Principal principal, @Valid @RequestBody OrdemDTO.Request.Cadastro request,
            @RequestHeader(name = "Idempotency-Key", required = false)
            @Pattern(regexp = "[A-Za-z0-9_-]{8,64}", message = "Chave de envio inválida") String chaveIdempotencia) {
        return service.registrar(Long.valueOf(principal.getName()), request, chaveIdempotencia);
    }

    @GetMapping
    @Operation(summary = "Lista as ordens do investidor autenticado, das mais recentes para as mais antigas")
    public ResponseEntity<ApiResult<List<OrdemDTO.Response.Ordem>>> listar(Principal principal) {
        return service.listar(Long.valueOf(principal.getName()));
    }

    @GetMapping("/{id}/rastreamento")
    @Operation(summary = "Reconstrói o ciclo de vida de uma ordem do investidor autenticado")
    public ResponseEntity<ApiResult<OrdemDTO.Response.Rastreamento>> rastrear(
            Principal principal, @PathVariable @Positive Long id) {
        return service.rastrear(Long.valueOf(principal.getName()), id);
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Cancela uma ordem pendente do investidor autenticado")
    public ResponseEntity<ApiResult<OrdemDTO.Response.Ordem>> cancelar(
            Principal principal, @PathVariable @Positive Long id) {
        return service.cancelar(Long.valueOf(principal.getName()), id);
    }
}
