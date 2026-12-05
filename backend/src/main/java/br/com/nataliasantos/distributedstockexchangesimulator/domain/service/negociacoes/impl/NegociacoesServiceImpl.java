package br.com.nataliasantos.distributedstockexchangesimulator.domain.service.negociacoes.impl;

import br.com.nataliasantos.distributedstockexchangesimulator.api.dto.negociacao.NegociacaoDTO;
import br.com.nataliasantos.distributedstockexchangesimulator.api.utils.ApiResult;
import br.com.nataliasantos.distributedstockexchangesimulator.api.utils.ApiResultUtil;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.repository.ativo.AtivoRepository;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.repository.negociacao.NegociacaoRepository;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.negociacoes.NegociacoesService;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.negociacoes.utils.NegociacoesUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class NegociacoesServiceImpl implements NegociacoesService {
    private static final int LIMITE_DO_ATIVO = 30;
    private static final int LIMITE_DO_INVESTIDOR = 100;

    private final NegociacaoRepository negociacaoRepository;
    private final AtivoRepository ativoRepository;
    private final ApiResultUtil<List<NegociacaoDTO.Response.Negociacao>> ativoResult;
    private final ApiResultUtil<List<NegociacaoDTO.Response.DoInvestidor>> investidorResult;

    @Override
    public ResponseEntity<ApiResult<List<NegociacaoDTO.Response.Negociacao>>> consultarDoAtivo(Long ativoId) {
        if (!ativoRepository.existsById(ativoId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Ativo não encontrado");
        }
        var negociacoes = negociacaoRepository.buscarRecentesDoAtivo(ativoId, PageRequest.of(0, LIMITE_DO_ATIVO))
                .stream()
                .map(NegociacoesUtil::paraResponse)
                .toList();
        return ativoResult.resultSucesso(HttpStatus.OK, negociacoes);
    }

    @Override
    public ResponseEntity<ApiResult<List<NegociacaoDTO.Response.DoInvestidor>>> consultarDoInvestidor(Long investidorId) {
        var negociacoes = negociacaoRepository.buscarDoInvestidor(investidorId, PageRequest.of(0, LIMITE_DO_INVESTIDOR))
                .stream()
                .map(negociacao -> NegociacoesUtil.paraInvestidor(negociacao, investidorId))
                .toList();
        return investidorResult.resultSucesso(HttpStatus.OK, negociacoes);
    }
}
