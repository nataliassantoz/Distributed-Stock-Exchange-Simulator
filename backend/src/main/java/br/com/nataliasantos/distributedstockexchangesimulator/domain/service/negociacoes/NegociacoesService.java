package br.com.nataliasantos.distributedstockexchangesimulator.domain.service.negociacoes;

import br.com.nataliasantos.distributedstockexchangesimulator.api.dto.negociacao.NegociacaoDTO;
import br.com.nataliasantos.distributedstockexchangesimulator.api.utils.ApiResult;
import org.springframework.http.ResponseEntity;

import java.util.List;

public interface NegociacoesService {
    ResponseEntity<ApiResult<List<NegociacaoDTO.Response.Negociacao>>> consultarDoAtivo(Long ativoId);

    ResponseEntity<ApiResult<List<NegociacaoDTO.Response.DoInvestidor>>> consultarDoInvestidor(Long investidorId);
}
