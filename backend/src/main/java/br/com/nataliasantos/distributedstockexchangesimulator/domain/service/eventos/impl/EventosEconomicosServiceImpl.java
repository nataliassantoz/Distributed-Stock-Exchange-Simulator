package br.com.nataliasantos.distributedstockexchangesimulator.domain.service.eventos.impl;

import br.com.nataliasantos.distributedstockexchangesimulator.api.dto.simulacao.SimulacaoDTO;
import br.com.nataliasantos.distributedstockexchangesimulator.api.utils.ApiResult;
import br.com.nataliasantos.distributedstockexchangesimulator.api.utils.ApiResultUtil;
import br.com.nataliasantos.distributedstockexchangesimulator.core.enums.TipoEventoEconomico;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.evento.EventoEconomico;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.repository.ativo.AtivoRepository;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.repository.evento.EventoEconomicoRepository;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.eventos.EventosEconomicosService;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.eventos.ReferenciaMercado;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.eventos.utils.EventosEconomicosUtil;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.mercado.EventoEconomicoDisparado;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@Service
@RequiredArgsConstructor
public class EventosEconomicosServiceImpl implements EventosEconomicosService {
    private static final int LIMITE_EVENTOS = 20;

    private final AtivoRepository ativoRepository;
    private final EventoEconomicoRepository eventoRepository;
    private final ReferenciaMercado referencias;
    private final ApplicationEventPublisher eventos;
    private final ApiResultUtil<SimulacaoDTO.Response.Evento> eventoResult;
    private final ApiResultUtil<List<SimulacaoDTO.Response.Evento>> listaResult;
    private final ApiResultUtil<List<SimulacaoDTO.Response.Referencia>> referenciasResult;

    @Override
    @Transactional
    public ResponseEntity<ApiResult<SimulacaoDTO.Response.Evento>> disparar(SimulacaoDTO.Request.Evento request) {
        var ativo = ativoRepository.findById(request.ativo())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Ativo não encontrado"));
        var descricao = request.descricao() == null || request.descricao().isBlank()
                ? "Queda de preço em " + ativo.getTicker() : request.descricao().strip();
        var ajuste = referencias.aplicarQueda(ativo.getId(), ativo.getPrecoAtual(), request.variacaoPercentual());
        var evento = eventoRepository.save(new EventoEconomico(ativo, TipoEventoEconomico.QUEDA_DE_PRECO,
                request.variacaoPercentual(), descricao, ajuste.anterior(), ajuste.atual()));
        eventos.publishEvent(new EventoEconomicoDisparado(evento.getId(), ativo.getId(), ativo.getTicker(),
                evento.getVariacaoPercentual(), descricao, ajuste.anterior(), ajuste.atual()));
        return eventoResult.resultSucesso(HttpStatus.CREATED, EventosEconomicosUtil.paraResponse(evento));
    }

    @Override
    @Transactional(readOnly = true)
    public ResponseEntity<ApiResult<List<SimulacaoDTO.Response.Evento>>> listar() {
        var lista = eventoRepository.buscarRecentes(PageRequest.of(0, LIMITE_EVENTOS)).stream()
                .map(EventosEconomicosUtil::paraResponse).toList();
        return listaResult.resultSucesso(HttpStatus.OK, lista);
    }

    @Override
    @Transactional(readOnly = true)
    public ResponseEntity<ApiResult<List<SimulacaoDTO.Response.Referencia>>> consultarReferencias() {
        var lista = ativoRepository.findAll(Sort.by("ticker")).stream()
                .map(ativo -> EventosEconomicosUtil.paraReferencia(ativo,
                        referencias.consultar(ativo.getId(), ativo.getPrecoAtual())))
                .toList();
        return referenciasResult.resultSucesso(HttpStatus.OK, lista);
    }
}
