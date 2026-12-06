package br.com.nataliasantos.distributedstockexchangesimulator.domain.service.ordens;

import br.com.nataliasantos.distributedstockexchangesimulator.api.dto.ordem.OrdemDTO;
import br.com.nataliasantos.distributedstockexchangesimulator.api.utils.ApiResult;
import org.springframework.http.ResponseEntity;

import java.util.List;

public interface OrdensService {
    ResponseEntity<ApiResult<OrdemDTO.Response.Ordem>> registrar(Long idInvestidor, OrdemDTO.Request.Cadastro request);

    ResponseEntity<ApiResult<OrdemDTO.Response.Ordem>> registrar(Long idInvestidor, OrdemDTO.Request.Cadastro request,
                                                                 String chaveIdempotencia);

    ResponseEntity<ApiResult<OrdemDTO.Response.Ordem>> cancelar(Long idInvestidor, Long idOrdem);

    ResponseEntity<ApiResult<List<OrdemDTO.Response.Ordem>>> listar(Long idInvestidor);

    ResponseEntity<ApiResult<OrdemDTO.Response.Rastreamento>> rastrear(Long idInvestidor, Long idOrdem);
}
