package br.com.nataliasantos.distributedstockexchangesimulator.api.controller.investidores;

import br.com.nataliasantos.distributedstockexchangesimulator.api.dto.investidor.InvestidorDTO;
import br.com.nataliasantos.distributedstockexchangesimulator.api.dto.negociacao.NegociacaoDTO;
import br.com.nataliasantos.distributedstockexchangesimulator.api.utils.ApiResult;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.investidores.InvestidoresService;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.negociacoes.NegociacoesService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/mercado/investidores")
@RequiredArgsConstructor
public class InvestidoresController {
    private final InvestidoresService service;
    private final NegociacoesService negociacoesService;

    @Operation(summary = "Consulta os investidores com sessões autenticadas ativas no mercado")
    @GetMapping
    public ResponseEntity<ApiResult<List<InvestidorDTO.Response.Investidor>>> consultar() {
        return service.consultar();
    }

    @Operation(summary = "Consulta os ativos da carteira do investidor autenticado")
    @GetMapping("/me/ativos")
    public ResponseEntity<ApiResult<List<InvestidorDTO.Response.Ativo>>> consultarAtivos(
            HttpServletRequest request, Authentication authentication) {
        var session = request.getSession(false);
        return service.consultarAtivos(session == null ? null : session.getId(),
                Long.valueOf(authentication.getName()));
    }

    @Operation(summary = "Consulta o saldo em caixa, reservado e disponível do investidor autenticado")
    @GetMapping("/me/saldo")
    public ResponseEntity<ApiResult<InvestidorDTO.Response.Saldo>> consultarSaldo(
            HttpServletRequest request, Authentication authentication) {
        var session = request.getSession(false);
        return service.consultarSaldo(session == null ? null : session.getId(),
                Long.valueOf(authentication.getName()));
    }

    @Operation(summary = "Consulta as negociações em que o investidor autenticado foi comprador ou vendedor")
    @GetMapping("/me/negociacoes")
    public ResponseEntity<ApiResult<List<NegociacaoDTO.Response.DoInvestidor>>> consultarNegociacoes(
            Authentication authentication) {
        return negociacoesService.consultarDoInvestidor(Long.valueOf(authentication.getName()));
    }
}
