package br.com.nataliasantos.distributedstockexchangesimulator.domain.service.ordens.impl;

import br.com.nataliasantos.distributedstockexchangesimulator.api.dto.ordem.OrdemDTO;
import br.com.nataliasantos.distributedstockexchangesimulator.api.utils.ApiResult;
import br.com.nataliasantos.distributedstockexchangesimulator.api.utils.ApiResultUtil;
import br.com.nataliasantos.distributedstockexchangesimulator.core.enums.EtapaOrdem;
import br.com.nataliasantos.distributedstockexchangesimulator.core.enums.StatusOrdem;
import br.com.nataliasantos.distributedstockexchangesimulator.core.enums.TipoOrdem;
import br.com.nataliasantos.distributedstockexchangesimulator.core.observabilidade.MetricasMercado;
import br.com.nataliasantos.distributedstockexchangesimulator.core.observabilidade.RastroOrdem;
import br.com.nataliasantos.distributedstockexchangesimulator.core.seguranca.AuditoriaSeguranca;
import br.com.nataliasantos.distributedstockexchangesimulator.core.seguranca.EventoSeguranca;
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
import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.mercado.OrdemRecusada;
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
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

@Service
@RequiredArgsConstructor
public class OrdensServiceImpl implements OrdensService {
    private static final int LIMITE_LISTAGEM = 100;
    private static final String OPERACAO_REGISTRAR = "registrar";
    private static final String OPERACAO_CANCELAR = "cancelar";
    private static final String RESULTADO_ACEITA = "aceita";
    private static final String RESULTADO_DUPLICADA = "duplicada";
    private static final String RESULTADO_RECUSADA = "recusada";
    private static final String RESULTADO_CANCELADA = "cancelada";
    private static final String RESULTADO_ERRO = "erro";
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
    private final ApiResultUtil<OrdemDTO.Response.Rastreamento> rastreamentoResult;
    private final RastroOrdem rastro;
    private final MetricasMercado metricas;
    private final AuditoriaSeguranca auditoria;

    @Override
    @Transactional
    public ResponseEntity<ApiResult<OrdemDTO.Response.Ordem>> registrar(Long idInvestidor, OrdemDTO.Request.Cadastro request) {
        return registrar(idInvestidor, request, null);
    }

    @Override
    @Transactional
    public ResponseEntity<ApiResult<OrdemDTO.Response.Ordem>> registrar(Long idInvestidor, OrdemDTO.Request.Cadastro request,
                                                                        String chaveIdempotencia) {
        var amostra = metricas.iniciar();
        var rastreio = RastroOrdem.novoRastreio();
        rastro.registrar(EtapaOrdem.ORDER_RECEIVED, rastreio, null, idInvestidor, null, RastroOrdem.detalhes(
                "ativoId", request.ativo(), "tipo", request.tipo(), "quantidade", request.quantidade(),
                "preco", request.preco(), "chaveEnvio", chaveIdempotencia));
        try {
            var resposta = processarRegistro(idInvestidor, request, chaveIdempotencia, rastreio);
            metricas.concluir(amostra, OPERACAO_REGISTRAR,
                    resposta.getStatusCode() == HttpStatus.CREATED ? RESULTADO_ACEITA : RESULTADO_DUPLICADA);
            return resposta;
        } catch (ResponseStatusException erro) {
            rastro.registrar(EtapaOrdem.ORDER_REJECTED, rastreio, null, idInvestidor, null, RastroOrdem.detalhes(
                    "operacao", OPERACAO_REGISTRAR, "status", erro.getStatusCode().value(), "motivo", erro.getReason()));
            metricas.concluir(amostra, OPERACAO_REGISTRAR, RESULTADO_RECUSADA);
            eventos.publishEvent(new OrdemRecusada(idInvestidor, request.ativo(), request.tipo(), request.quantidade(),
                    request.preco(), erro.getStatusCode().value(), erro.getReason(), rastreio));
            throw erro;
        } catch (RuntimeException erro) {
            rastro.registrar(EtapaOrdem.ORDER_REJECTED, rastreio, null, idInvestidor, null, RastroOrdem.detalhes(
                    "operacao", OPERACAO_REGISTRAR, "motivo", erro.getClass().getSimpleName()));
            metricas.concluir(amostra, OPERACAO_REGISTRAR, RESULTADO_ERRO);
            throw erro;
        }
    }

    private ResponseEntity<ApiResult<OrdemDTO.Response.Ordem>> processarRegistro(
            Long idInvestidor, OrdemDTO.Request.Cadastro request, String chaveIdempotencia, String rastreio) {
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
                rastro.registrar(EtapaOrdem.ORDER_DUPLICATE, ordem, RastroOrdem.detalhes(
                        "chaveEnvio", chaveIdempotencia, "rastreioDoReenvio", rastreio, "status", ordem.getStatus()));
                return resultUtil.resultSucesso(HttpStatus.OK, ENVIO_REPETIDO, OrdensUtil.paraResponse(ordem));
            }
        }

        var investidor = usuarioRepository.getReferenceById(idInvestidor);
        var ordem = new Ordem(investidor, ativo, request.tipo(), quantidade, request.preco(),
                ativo.proximaSequenciaOrdem());
        ordem.identificarEnvio(chaveIdempotencia);
        ordem.rastrear(rastreio);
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
        rastro.registrar(EtapaOrdem.RESERVE_CREATED, ordem, ordem.getTipo() == TipoOrdem.COMPRA
                ? RastroOrdem.detalhes("valorReservado", ordem.getPreco().multiply(BigDecimal.valueOf(quantidade)))
                : RastroOrdem.detalhes("acoesReservadas", quantidade));
        rastro.registrar(EtapaOrdem.ORDER_REGISTERED, ordem, RastroOrdem.detalhes(
                "tipo", ordem.getTipo(), "quantidade", quantidade, "preco", ordem.getPreco(),
                "sequenciaChegada", ordem.getSequenciaChegada()));
        if (!negociacoes.isEmpty()) {
            rastro.registrar(EtapaOrdem.MATCH_FOUND, ordem, RastroOrdem.detalhes(
                    "contrapartes", negociacoes.size(),
                    "ordensContraparte", negociacoes.stream().map(negociacao -> contraparte(ordem, negociacao).getId()).toList()));
        }
        negociacoes.forEach(this::executePartialMatch);
        if (!negociacoes.isEmpty()) {
            registrarSituacao(ordem);
        }
        if (ordem.getStatus() == StatusOrdem.PENDENTE) {
            rastro.registrar(EtapaOrdem.ORDER_BOOKED, ordem, RastroOrdem.detalhes(
                    "quantidadeRestante", ordem.getQuantidadeRestante(), "preco", ordem.getPreco()));
        }
        eventos.publishEvent(new MercadoAtualizado(ativo.getId(), ativo.getTicker(), ativo.getPrecoAtual()));
        publicarOrdensAtualizadas(ordem, negociacoes);
        return resultUtil.resultSucesso(HttpStatus.CREATED, OrdensUtil.paraResponse(ordem));
    }

    private static Ordem contraparte(Ordem ordem, Negociacao negociacao) {
        return ordem.getTipo() == TipoOrdem.COMPRA ? negociacao.getOrdemVenda() : negociacao.getOrdemCompra();
    }

    private void registrarSituacao(Ordem ordem) {
        if (ordem.getStatus() == StatusOrdem.EXECUTADA) {
            rastro.registrar(EtapaOrdem.ORDER_FILLED, ordem, RastroOrdem.detalhes("quantidade", ordem.getQuantidade()));
        } else {
            rastro.registrar(EtapaOrdem.ORDER_PARTIALLY_FILLED, ordem, RastroOrdem.detalhes(
                    "executada", ordem.getQuantidade() - ordem.getQuantidadeRestante(),
                    "quantidadeRestante", ordem.getQuantidadeRestante()));
        }
    }

    private void publicarOrdensAtualizadas(Ordem entrante, List<Negociacao> negociacoes) {
        int executada = 0;
        var valor = BigDecimal.ZERO;
        for (var negociacao : negociacoes) {
            eventos.publishEvent(OrdensUtil.paraEvento(contraparte(entrante, negociacao), negociacao.getQuantidade(),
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
        posicaoComprador.creditar(quantidade, preco);

        ativo.setPrecoAtual(preco);
        negociacaoRepository.save(negociacao);
        metricas.negociacao(quantidade, preco);
        registrarNegociacao(compra, venda, negociacao);
        registrarNegociacao(venda, compra, negociacao);
    }

    private void registrarNegociacao(Ordem ordem, Ordem outra, Negociacao negociacao) {
        rastro.registrar(EtapaOrdem.TRADE_EXECUTED, ordem, RastroOrdem.detalhes(
                "negociacaoId", negociacao.getId(), "quantidade", negociacao.getQuantidade(),
                "precoExecucao", negociacao.getPrecoExecucao(), "ordemContraparte", outra.getId(),
                "rastreioContraparte", outra.getRastreio()));
        if (outra.getSequenciaChegada() > ordem.getSequenciaChegada()) {
            registrarSituacao(ordem);
        }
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
    @Transactional(readOnly = true)
    public ResponseEntity<ApiResult<OrdemDTO.Response.Rastreamento>> rastrear(Long idInvestidor, Long idOrdem) {
        var ordem = ordemDoInvestidor(idInvestidor, idOrdem, "rastrear");
        var registros = ordem.getRastreio() == null ? List.<RastroOrdem.Registro>of() : rastro.doRastreio(ordem.getRastreio());
        if (registros.isEmpty()) {
            return rastreamentoResult.resultSucesso(HttpStatus.OK, rastreamento(ordem, "banco",
                    OrdensUtil.etapasDoBanco(ordem, negociacaoRepository.buscarDaOrdem(ordem.getId()))));
        }
        var etapas = new ArrayList<OrdemDTO.Response.Etapa>();
        boolean completo = registros.getFirst().etapa() == EtapaOrdem.ORDER_RECEIVED;
        if (!completo) {
            etapas.addAll(OrdensUtil.historicoAnterior(ordem, negociacaoRepository.buscarDaOrdem(ordem.getId()),
                    registros));
        }
        registros.stream().map(OrdensUtil::paraEtapa).forEach(etapas::add);
        return rastreamentoResult.resultSucesso(HttpStatus.OK,
                rastreamento(ordem, completo ? "eventos" : "misto", etapas));
    }

    private Ordem ordemDoInvestidor(Long idInvestidor, Long idOrdem, String operacao) {
        var ordem = ordemRepository.findById(idOrdem)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Ordem não encontrada"));
        var dono = ordem.getInvestidor().getId();
        if (!dono.equals(idInvestidor)) {
            auditoria.registrar(EventoSeguranca.ACESSO_NEGADO, idInvestidor, "recurso", "ordem",
                    "recursoId", idOrdem, "operacao", operacao, "donoId", dono);
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Ordem não encontrada");
        }
        return ordem;
    }

    private static OrdemDTO.Response.Rastreamento rastreamento(Ordem ordem, String origem,
                                                               List<OrdemDTO.Response.Etapa> etapas) {
        return new OrdemDTO.Response.Rastreamento(ordem.getId(), ordem.getRastreio(), ordem.getAtivo().getTicker(),
                ordem.getTipo(), ordem.getStatus(), origem, etapas);
    }

    @Override
    @Transactional
    public ResponseEntity<ApiResult<OrdemDTO.Response.Ordem>> cancelar(Long idInvestidor, Long idOrdem) {
        var amostra = metricas.iniciar();
        try {
            var resposta = processarCancelamento(idInvestidor, idOrdem);
            metricas.concluir(amostra, OPERACAO_CANCELAR, RESULTADO_CANCELADA);
            return resposta;
        } catch (ResponseStatusException erro) {
            metricas.concluir(amostra, OPERACAO_CANCELAR, RESULTADO_RECUSADA);
            throw erro;
        } catch (RuntimeException erro) {
            metricas.concluir(amostra, OPERACAO_CANCELAR, RESULTADO_ERRO);
            throw erro;
        }
    }

    private ResponseEntity<ApiResult<OrdemDTO.Response.Ordem>> processarCancelamento(Long idInvestidor, Long idOrdem) {
        var idAtivo = ordemRepository.buscarAtivoDaOrdem(idOrdem, idInvestidor)
                .orElseThrow(() -> {
                    ordemDoInvestidor(idInvestidor, idOrdem, "cancelar");
                    return new ResponseStatusException(HttpStatus.NOT_FOUND, "Ordem não encontrada");
                });

        var ativo = ativoRepository.buscarParaAtualizacao(idAtivo)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Ativo não encontrado"));

        var ordem = ordemRepository.findById(idOrdem)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Ordem não encontrada"));

        if (ordem.getStatus() != StatusOrdem.CANCELADA) {
            rastro.registrar(EtapaOrdem.CANCEL_REQUESTED, ordem, RastroOrdem.detalhes(
                    "status", ordem.getStatus(), "quantidadeRestante", ordem.getQuantidadeRestante()));
            if (ordem.getStatus() != StatusOrdem.PENDENTE || ordem.getQuantidadeRestante() <= 0) {
                rastro.registrar(EtapaOrdem.ORDER_REJECTED, ordem, RastroOrdem.detalhes(
                        "operacao", OPERACAO_CANCELAR, "status", HttpStatus.CONFLICT.value(),
                        "motivo", "A ordem não está aberta para cancelamento"));
                throw new ResponseStatusException(HttpStatus.CONFLICT, "A ordem não está aberta para cancelamento");
            }
            if (ordem.isReservaAtiva()) {
                liberarReserva(idInvestidor, idAtivo, ordem);
                rastro.registrar(EtapaOrdem.RESERVE_RELEASED, ordem, ordem.getTipo() == TipoOrdem.COMPRA
                        ? RastroOrdem.detalhes("valorLiberado",
                                ordem.getPreco().multiply(BigDecimal.valueOf(ordem.getQuantidadeRestante())))
                        : RastroOrdem.detalhes("acoesLiberadas", ordem.getQuantidadeRestante()));
                eventos.publishEvent(new MercadoAtualizado(idAtivo, ativo.getTicker(), ativo.getPrecoAtual()));
            }
            ordem.cancelar();
            rastro.registrar(EtapaOrdem.ORDER_CANCELLED, ordem, RastroOrdem.detalhes(
                    "quantidadeCancelada", ordem.getQuantidadeRestante()));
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
