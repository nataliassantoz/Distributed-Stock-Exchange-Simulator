package br.com.nataliasantos.distributedstockexchangesimulator.domain.service.ativos.impl;

import br.com.nataliasantos.distributedstockexchangesimulator.api.dto.ativo.AtivoDTO;
import br.com.nataliasantos.distributedstockexchangesimulator.api.utils.ApiResult;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.repository.ativo.AtivoRepository;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.repository.negociacao.NegociacaoRepository;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.repository.negociacao.VolumeAtivo;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.ativos.AtivosService;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.ativos.utils.AtivosUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.http.HttpStatus;
import br.com.nataliasantos.distributedstockexchangesimulator.api.utils.ApiResultUtil;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AtivosServiceImpl implements AtivosService {
    private final AtivoRepository ativoRepository;
    private final NegociacaoRepository negociacaoRepository;
    private final ApiResultUtil<List<AtivoDTO.Response.Ativo>> resultUtil;

    @Override
    public ResponseEntity<ApiResult<List<AtivoDTO.Response.Ativo>>> consultar(String nome, String codigo) {
        var encontrados = ativoRepository.findByNomeContainingIgnoreCaseAndTickerContainingIgnoreCaseOrderByTickerAsc(
                AtivosUtil.normalizarFiltro(nome), AtivosUtil.normalizarFiltro(codigo));
        var volumes = encontrados.isEmpty() ? Map.<Long, VolumeAtivo>of()
                : negociacaoRepository.somarVolumePorAtivo().stream()
                        .collect(Collectors.toMap(VolumeAtivo::ativoId, Function.identity()));
        var ativos = encontrados.stream()
                .map(ativo -> AtivosUtil.paraResponse(ativo, volumes.get(ativo.getId())))
                .toList();
        return resultUtil.resultSucesso(HttpStatus.OK, ativos);
    }
}
