package br.com.nataliasantos.distributedstockexchangesimulator.domain.service.ordens.impl;

import br.com.nataliasantos.distributedstockexchangesimulator.api.dto.ordem.OrdemDTO;
import br.com.nataliasantos.distributedstockexchangesimulator.api.utils.ApiResult;
import br.com.nataliasantos.distributedstockexchangesimulator.api.utils.ApiResultUtil;
import br.com.nataliasantos.distributedstockexchangesimulator.core.enums.StatusOrdem;
import br.com.nataliasantos.distributedstockexchangesimulator.core.enums.TipoOrdem;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.carteira.Posicao;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.negociacao.Negociacao;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.ordem.Ordem;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.usuario.Usuario;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.repository.ativo.AtivoRepository;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.repository.carteira.PosicaoRepository;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.repository.negociacao.NegociacaoRepository;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.repository.ordem.OrdemRepository;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.repository.usuario.UsuarioRepository;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.matching.MatchingEngine;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.ordens.OrdensService;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.ordens.utils.OrdensUtil;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.mercado.MercadoAtualizado;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.stream.Stream;

@Service
@RequiredArgsConstructor
public class OrdensServiceImpl implements OrdensService {
    private static final int LIMITE_LISTAGEM = 100;
    private static final String ENVIO_REPETIDO =
            "Esta ordem já havia sido registrada. Nenhuma ordem duplicada foi criada.";

    private final UsuarioRepository usuarioRepository;
    private final AtivoRepository ativoRepository;
    private final OrdemRepository ordemRepository;
    private final PosicaoRepository posicaoRepository;
    private final NegociacaoRepository negociacaoRepository;
    private final MatchingEngine matchingEngine;
    private final ApplicationEventPublisher eventos;
    private final ApiResultUtil<OrdemDTO.Response.Ordem> resultUtil;
    private final ApiResultUtil<List<OrdemDTO.Response.Ordem>> listaResult;

    @Override
    @Transactional
    public ResponseEntity<ApiResult<OrdemDTO.Response.Ordem>> registrar(Long idInvestidor, OrdemDTO.Request.Cadastro request) {
        return registrar(idInvestidor, request, null);
    }

    @Override
    @Transactional
    public ResponseEntity<ApiResult<OrdemDTO.Response.Ordem>> registrar(Long idInvestidor, OrdemDTO.Request.Cadastro request,
                                                                        String chaveIdempotencia) {

        var ativo = ativoRepository.buscarParaAtualizacao(request.ativo())
                .orElseThrow(() ->
                        new ResponseStatusException(HttpStatus.NOT_FOUND, "Ativo não encontrado"));

        int quantidade = request.quantidade().intValueExact();
        if (chaveIdempotencia != null) {
            var existente = ordemRepository.findByInvestidorIdAndChaveIdempotencia(idInvestidor, chaveIdempotencia);
            if (existente.isPresent()) {
                var ordem = existente.get();
                if (!ordem.mesmoConteudo(ativo.getId(), request.tipo(), quantidade, request.preco())) {
                    throw new ResponseStatusException(HttpStatus.CONFLICT,
                            "Esta chave de envio já foi usada por outra ordem");
                }
                return resultUtil.resultSucesso(HttpStatus.OK, ENVIO_REPETIDO, OrdensUtil.paraResponse(ordem));
            }
        }

        var investidor = usuarioRepository.getReferenceById(idInvestidor);
        var ordem = new Ordem(investidor, ativo, request.tipo(), quantidade, request.preco(),
                ativo.proximaSequenciaOrdem());
        ordem.identificarEnvio(chaveIdempotencia);
        ordem.ativarReserva();

        var negociacoes = matchingEngine.buscarCorrespondencias(ordem).stream()
                .map(correspondencia -> prepararNegociacao(ordem, correspondencia))
                .toList();

        // O ativo serializa o livro. Os investidores seguem a mesma ordem de bloqueio em todos os ativos.
        var participantes = negociacoes.stream().flatMap(negociacao -> Stream.of(
                negociacao.getOrdemCompra().getInvestidor().getId(),
                negociacao.getOrdemVenda().getInvestidor().getId()));
        Stream.concat(Stream.of(idInvestidor), participantes)
                .distinct()
                .sorted()
                .forEach(id -> usuarioRepository.buscarParaAtualizacao(id)
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Investidor não encontrado")));

        if (ordem.getTipo() == TipoOrdem.COMPRA) {
            reservarSaldo(investidor, ordem.getPreco().multiply(BigDecimal.valueOf(quantidade)));
        } else {
            reservarAtivo(idInvestidor, ativo.getId(), quantidade);
        }

        ordemRepository.save(ordem);
        negociacoes.forEach(this::executePartialMatch);
        eventos.publishEvent(new MercadoAtualizado(ativo.getId(), ativo.getTicker(), ativo.getPrecoAtual()));
        publicarOrdensAtualizadas(ordem, negociacoes);
        return resultUtil.resultSucesso(HttpStatus.CREATED, OrdensUtil.paraResponse(ordem));
    }

    private void publicarOrdensAtualizadas(Ordem entrante, List<Negociacao> negociacoes) {
        int executada = 0;
        var valor = BigDecimal.ZERO;
        for (var negociacao : negociacoes) {
            var contraparte = entrante.getTipo() == TipoOrdem.COMPRA
                    ? negociacao.getOrdemVenda() : negociacao.getOrdemCompra();
            eventos.publishEvent(OrdensUtil.paraEvento(contraparte, negociacao.getQuantidade(),
                    negociacao.getPrecoExecucao()));
            executada += negociacao.getQuantidade();
            valor = valor.add(negociacao.getPrecoExecucao().multiply(BigDecimal.valueOf(negociacao.getQuantidade())));
        }
        var precoMedio = executada == 0 ? null
                : valor.divide(BigDecimal.valueOf(executada), 2, RoundingMode.HALF_UP);
        eventos.publishEvent(OrdensUtil.paraEvento(entrante, executada, precoMedio));
    }

    private Negociacao prepararNegociacao(Ordem entrante, MatchingEngine.Correspondencia correspondencia) {
        var contraparte = ordemRepository.findById(correspondencia.ordemContraparteId()).orElseThrow();
        if (entrante.getTipo() == TipoOrdem.COMPRA) {
            return new Negociacao(entrante, contraparte, correspondencia.quantidade(), correspondencia.preco());
        }
        return new Negociacao(contraparte, entrante, correspondencia.quantidade(), correspondencia.preco());
    }

    private void executePartialMatch(Negociacao negociacao) {
        var compra = negociacao.getOrdemCompra();
        var venda = negociacao.getOrdemVenda();
        var ativo = compra.getAtivo();
        int quantidade = negociacao.getQuantidade();
        var preco = negociacao.getPrecoExecucao();

        compra.updateRemainingQuantity(quantidade);
        venda.updateRemainingQuantity(quantidade);

        var comprador = compra.getInvestidor();
        var vendedor = venda.getInvestidor();
        var unidades = BigDecimal.valueOf(quantidade);
        var valor = preco.multiply(unidades);
        var valorReservado = compra.getPreco().multiply(unidades);
        comprador.setSaldoReservado(comprador.getSaldoReservado().subtract(valorReservado));
        comprador.setSaldoCaixa(comprador.getSaldoCaixa().subtract(valor));
        vendedor.setSaldoCaixa(vendedor.getSaldoCaixa().add(valor));

        var posicaoVendedor = posicaoRepository.findByUsuarioIdAndAtivoId(vendedor.getId(), ativo.getId()).orElseThrow();
        posicaoVendedor.consumirReserva(quantidade);
        var posicaoComprador = posicaoRepository.findByUsuarioIdAndAtivoId(comprador.getId(), ativo.getId())
                .orElseGet(() -> posicaoRepository.save(new Posicao(comprador, ativo)));
        posicaoComprador.creditar(quantidade);

        ativo.setPrecoAtual(preco);
        negociacaoRepository.save(negociacao);
    }

    @Override
    @Transactional(readOnly = true)
    public ResponseEntity<ApiResult<List<OrdemDTO.Response.Ordem>>> listar(Long idInvestidor) {
        var ordens = ordemRepository.buscarDoInvestidor(idInvestidor, PageRequest.of(0, LIMITE_LISTAGEM)).stream()
                .map(OrdensUtil::paraResponse)
                .toList();
        return listaResult.resultSucesso(HttpStatus.OK, ordens);
    }

    @Override
    @Transactional
    public ResponseEntity<ApiResult<OrdemDTO.Response.Ordem>> cancelar(Long idInvestidor, Long idOrdem) {
        var idAtivo = ordemRepository.buscarAtivoDaOrdem(idOrdem, idInvestidor)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Ordem não encontrada"));

        var ativo = ativoRepository.buscarParaAtualizacao(idAtivo)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Ativo não encontrado"));

        var ordem = ordemRepository.findById(idOrdem)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Ordem não encontrada"));

        if (ordem.getStatus() != StatusOrdem.CANCELADA) {
            if (ordem.getStatus() != StatusOrdem.PENDENTE || ordem.getQuantidadeRestante() <= 0) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "A ordem não está aberta para cancelamento");
            }
            if (ordem.isReservaAtiva()) {
                liberarReserva(idInvestidor, idAtivo, ordem);
                eventos.publishEvent(new MercadoAtualizado(idAtivo, ativo.getTicker(), ativo.getPrecoAtual()));
            }
            ordem.cancelar();
            eventos.publishEvent(OrdensUtil.paraEvento(ordem, 0, null));
        }

        return resultUtil.resultSucesso(HttpStatus.OK, OrdensUtil.paraResponse(ordem));
    }

    private void liberarReserva(Long idInvestidor, Long idAtivo, Ordem ordem) {
        int quantidade = ordem.getQuantidadeRestante();
        if (ordem.getTipo() == TipoOrdem.COMPRA) {
            var investidor = usuarioRepository.buscarParaAtualizacao(idInvestidor)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Investidor não encontrado"));
            var valor = ordem.getPreco().multiply(BigDecimal.valueOf(quantidade));
            if (investidor.getSaldoReservado().compareTo(valor) < 0) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Saldo reservado insuficiente para cancelar a ordem");
            }
            investidor.setSaldoReservado(investidor.getSaldoReservado().subtract(valor));
        } else {
            var posicao = posicaoRepository.findByUsuarioIdAndAtivoId(idInvestidor, idAtivo)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "Posição da ordem não encontrada"));
            if (posicao.getQuantidadeReservada() < quantidade) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Quantidade reservada insuficiente para cancelar a ordem");
            }
            posicao.liberarReserva(quantidade);
        }
    }

    private void reservarSaldo(Usuario investidor, BigDecimal valor) {
        var saldoDisponivel = investidor.getSaldoCaixa().subtract(investidor.getSaldoReservado());
        if (saldoDisponivel.compareTo(valor) < 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Saldo disponível insuficiente para a compra");
        }
        investidor.setSaldoReservado(investidor.getSaldoReservado().add(valor));
    }

    private void reservarAtivo(Long idInvestidor, Long idAtivo, int quantidade) {
        var posicao = posicaoRepository.findByUsuarioIdAndAtivoId(idInvestidor, idAtivo).orElse(null);
        if (posicao == null || posicao.getQuantidadeDisponivel() < quantidade) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Quantidade disponível insuficiente para a venda");
        }
        posicao.reservar(quantidade);
    }
}
