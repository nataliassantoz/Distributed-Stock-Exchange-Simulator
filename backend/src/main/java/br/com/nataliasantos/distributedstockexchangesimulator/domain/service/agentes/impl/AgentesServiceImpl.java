package br.com.nataliasantos.distributedstockexchangesimulator.domain.service.agentes.impl;

import br.com.nataliasantos.distributedstockexchangesimulator.core.observabilidade.CorrelacaoFilter;
import org.slf4j.MDC;
import br.com.nataliasantos.distributedstockexchangesimulator.api.dto.ordem.OrdemDTO;
import br.com.nataliasantos.distributedstockexchangesimulator.api.dto.simulacao.SimulacaoDTO;
import br.com.nataliasantos.distributedstockexchangesimulator.api.utils.ApiResult;
import br.com.nataliasantos.distributedstockexchangesimulator.api.utils.ApiResultUtil;
import br.com.nataliasantos.distributedstockexchangesimulator.core.enums.AcaoAgente;
import br.com.nataliasantos.distributedstockexchangesimulator.core.enums.PerfilAgente;
import br.com.nataliasantos.distributedstockexchangesimulator.core.enums.ResultadoAtividade;
import br.com.nataliasantos.distributedstockexchangesimulator.core.enums.StatusOrdem;
import br.com.nataliasantos.distributedstockexchangesimulator.core.enums.TipoOrdem;
import br.com.nataliasantos.distributedstockexchangesimulator.core.enums.TipoUsuario;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.agente.Agente;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.agente.AtividadeAgente;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.carteira.Posicao;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.ordem.Ordem;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.orderbook.OrderBook;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.usuario.Usuario;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.repository.agente.AgenteRepository;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.repository.agente.AtividadeAgenteRepository;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.repository.ativo.AtivoRepository;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.repository.carteira.PosicaoRepository;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.repository.negociacao.NegociacaoRepository;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.repository.ordem.OrdemRepository;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.repository.usuario.UsuarioRepository;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.agentes.AgentesService;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.agentes.ExecucaoAgenteAlterada;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.agentes.ParametrosAgentes;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.agentes.estrategia.CenarioMercado;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.agentes.estrategia.Decisao;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.agentes.estrategia.Estrategia;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.agentes.utils.AgentesUtil;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.eventos.ReferenciaMercado;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.orderbook.OrderBookService;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.ordens.OrdensService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.UUID;
import java.util.random.RandomGenerator;
import java.util.stream.Collectors;

@Slf4j
@Service
public class AgentesServiceImpl implements AgentesService {
    private static final int LIMITE_ATIVIDADES = 50;
    private static final int LIMITE_ORDENS = 200;
    private static final int JANELA_NEGOCIOS = 6;

    private final AgenteRepository agenteRepository;
    private final AtividadeAgenteRepository atividadeRepository;
    private final UsuarioRepository usuarioRepository;
    private final AtivoRepository ativoRepository;
    private final PosicaoRepository posicaoRepository;
    private final OrdemRepository ordemRepository;
    private final NegociacaoRepository negociacaoRepository;
    private final OrderBookService orderBookService;
    private final OrdensService ordensService;
    private final ReferenciaMercado referencias;
    private final ParametrosAgentes parametros;
    private final PasswordEncoder encoder;
    private final ApplicationEventPublisher eventos;
    private final TransactionTemplate leitura;
    private final Map<PerfilAgente, Estrategia> estrategias = new EnumMap<>(PerfilAgente.class);
    private final RandomGenerator aleatorio = new Random();
    private final ApiResultUtil<SimulacaoDTO.Response.Agente> agenteResult;
    private final ApiResultUtil<List<SimulacaoDTO.Response.Agente>> listaResult;
    private final ApiResultUtil<List<SimulacaoDTO.Response.Atividade>> atividadesResult;

    public AgentesServiceImpl(AgenteRepository agenteRepository, AtividadeAgenteRepository atividadeRepository,
                              UsuarioRepository usuarioRepository, AtivoRepository ativoRepository,
                              PosicaoRepository posicaoRepository, OrdemRepository ordemRepository,
                              NegociacaoRepository negociacaoRepository, OrderBookService orderBookService,
                              OrdensService ordensService, ReferenciaMercado referencias, ParametrosAgentes parametros,
                              PasswordEncoder encoder, ApplicationEventPublisher eventos,
                              PlatformTransactionManager transacoes, List<Estrategia> estrategias,
                              ApiResultUtil<SimulacaoDTO.Response.Agente> agenteResult,
                              ApiResultUtil<List<SimulacaoDTO.Response.Agente>> listaResult,
                              ApiResultUtil<List<SimulacaoDTO.Response.Atividade>> atividadesResult) {
        this.agenteRepository = agenteRepository;
        this.atividadeRepository = atividadeRepository;
        this.usuarioRepository = usuarioRepository;
        this.ativoRepository = ativoRepository;
        this.posicaoRepository = posicaoRepository;
        this.ordemRepository = ordemRepository;
        this.negociacaoRepository = negociacaoRepository;
        this.orderBookService = orderBookService;
        this.ordensService = ordensService;
        this.referencias = referencias;
        this.parametros = parametros;
        this.encoder = encoder;
        this.eventos = eventos;
        this.leitura = new TransactionTemplate(transacoes);
        this.leitura.setReadOnly(true);
        estrategias.forEach(estrategia -> this.estrategias.put(estrategia.perfil(), estrategia));
        this.agenteResult = agenteResult;
        this.listaResult = listaResult;
        this.atividadesResult = atividadesResult;
    }

    @Override
    @Transactional(readOnly = true)
    public ResponseEntity<ApiResult<List<SimulacaoDTO.Response.Agente>>> listar() {
        var agentes = agenteRepository.listarComUsuario().stream().map(this::paraResponse).toList();
        return listaResult.resultSucesso(HttpStatus.OK, agentes);
    }

    @Override
    @Transactional
    public ResponseEntity<ApiResult<SimulacaoDTO.Response.Agente>> iniciar(Long id) {
        var agente = buscar(id);
        distribuirAcoes(agente.getUsuario());
        agente.iniciar();
        eventos.publishEvent(new ExecucaoAgenteAlterada(agente.getId(), agente.getPerfil(), true));
        return agenteResult.resultSucesso(HttpStatus.OK, paraResponse(agente));
    }

    @Override
    @Transactional
    public ResponseEntity<ApiResult<SimulacaoDTO.Response.Agente>> parar(Long id) {
        var agente = buscar(id);
        agente.parar();
        eventos.publishEvent(new ExecucaoAgenteAlterada(agente.getId(), agente.getPerfil(), false));
        return agenteResult.resultSucesso(HttpStatus.OK, paraResponse(agente));
    }

    @Override
    @Transactional(readOnly = true)
    public ResponseEntity<ApiResult<List<SimulacaoDTO.Response.Atividade>>> listarAtividades(Long agenteId, Integer limite) {
        int tamanho = limite == null ? 30 : Math.clamp(limite, 1, LIMITE_ATIVIDADES);
        var pagina = PageRequest.of(0, tamanho);
        var lista = agenteId == null
                ? atividadeRepository.buscarRecentes(pagina)
                : atividadeRepository.buscarDoAgente(agenteId, pagina);
        return atividadesResult.resultSucesso(HttpStatus.OK, lista.stream().map(AgentesUtil::paraResponse).toList());
    }

    @Override
    @Transactional
    public void prepararAgentes() {
        for (var perfil : PerfilAgente.values()) {
            var agente = agenteRepository.findByPerfil(perfil).orElseGet(() -> criar(perfil));
            distribuirAcoes(agente.getUsuario());
        }
    }

    @Override
    @Transactional(readOnly = true)
    public List<AgenteAgendado> agentesEmExecucao() {
        return agenteRepository.findByExecutandoTrue().stream()
                .map(agente -> new AgenteAgendado(agente.getId(), agente.getPerfil()))
                .toList();
    }

    @Override
    public void executarRodada(Long agenteId) {
        MDC.put(CorrelacaoFilter.CHAVE_MDC, "AGENTE-" + agenteId + "-" + CorrelacaoFilter.novo().substring(0, 8));
        try {
            executarRodadaRastreada(agenteId);
        } finally {
            MDC.remove(CorrelacaoFilter.CHAVE_MDC);
        }
    }

    private void executarRodadaRastreada(Long agenteId) {
        var rodada = leitura.execute(status -> montarRodada(agenteId));
        if (rodada == null) {
            return;
        }
        var estrategia = estrategias.get(rodada.perfil());
        for (var cenario : rodada.cenarios()) {
            for (var decisao : estrategia.decidir(cenario, aleatorio)) {
                executar(rodada, cenario, decisao);
            }
            ativoRepository.findById(cenario.ativoId())
                    .ifPresent(ativo -> referencias.acompanhar(ativo.getId(), ativo.getPrecoAtual()));
        }
    }

    private record Rodada(Long agenteId, Long investidorId, PerfilAgente perfil, List<CenarioMercado> cenarios) {}

    private Rodada montarRodada(Long agenteId) {
        var agente = agenteRepository.findById(agenteId).orElse(null);
        if (agente == null || !agente.isExecutando()) {
            return null;
        }
        var usuario = agente.getUsuario();
        var investidorId = usuario.getId();
        var saldoDisponivel = usuario.getSaldoCaixa().subtract(usuario.getSaldoReservado());
        var acoes = posicaoRepository.consultarPorUsuario(investidorId).stream()
                .collect(Collectors.toMap(posicao -> posicao.getAtivo().getId(), Posicao::getQuantidadeDisponivel));
        var abertas = ordemRepository.buscarDoInvestidor(investidorId, PageRequest.of(0, LIMITE_ORDENS)).stream()
                .filter(ordem -> ordem.getStatus() == StatusOrdem.PENDENTE && ordem.isReservaAtiva())
                .collect(Collectors.groupingBy(ordem -> ordem.getAtivo().getId()));

        var cenarios = new ArrayList<CenarioMercado>();
        for (var ativo : ativoRepository.findAll(Sort.by("ticker"))) {
            var livro = orderBookService.consultar(ativo.getId());
            var ultimos = negociacaoRepository.buscarRecentesDoAtivo(ativo.getId(), PageRequest.of(0, JANELA_NEGOCIOS))
                    .stream().map(negociacao -> negociacao.getPrecoExecucao()).toList();
            var ordensAbertas = abertas.getOrDefault(ativo.getId(), List.of()).stream()
                    .map(this::paraOrdemAberta).toList();
            cenarios.add(new CenarioMercado(ativo.getId(), ativo.getTicker(), ativo.getPrecoAtual(),
                    referencias.consultar(ativo.getId(), ativo.getPrecoAtual()),
                    melhorPreco(livro.compras().ordens(), investidorId), melhorPreco(livro.vendas().ordens(), investidorId),
                    ultimos, saldoDisponivel, acoes.getOrDefault(ativo.getId(), 0), ordensAbertas));
        }
        return new Rodada(agente.getId(), investidorId, agente.getPerfil(), cenarios);
    }

    private BigDecimal melhorPreco(List<OrderBook.Oferta> ofertas, Long investidorId) {
        return ofertas.stream().filter(oferta -> !Objects.equals(oferta.investidorId(), investidorId))
                .map(OrderBook.Oferta::preco).findFirst().orElse(null);
    }

    private CenarioMercado.OrdemAberta paraOrdemAberta(Ordem ordem) {
        return new CenarioMercado.OrdemAberta(ordem.getId(), ordem.getTipo(), ordem.getPreco(), ordem.getQuantidadeRestante());
    }

    private void executar(Rodada rodada, CenarioMercado cenario, Decisao decisao) {
        switch (decisao) {
            case Decisao.Enviar envio -> {
                var acao = envio.tipo() == TipoOrdem.COMPRA ? AcaoAgente.COMPRA : AcaoAgente.VENDA;
                try {
                    var ordem = ordensService.registrar(rodada.investidorId(), new OrdemDTO.Request.Cadastro(
                            cenario.ativoId(), envio.tipo(), BigDecimal.valueOf(envio.quantidade()), envio.preco()))
                            .getBody().getDados();
                    registrar(rodada, cenario, ordem.id(), acao, envio.quantidade(), envio.preco(),
                            AgentesUtil.resultado(ordem), envio.motivo());
                } catch (ResponseStatusException erro) {
                    registrar(rodada, cenario, null, acao, envio.quantidade(), envio.preco(),
                            ResultadoAtividade.RECUSADA, envio.motivo() + " (recusada: " + erro.getReason() + ")");
                }
            }
            case Decisao.Cancelar cancelamento -> {
                try {
                    var ordem = ordensService.cancelar(rodada.investidorId(), cancelamento.ordemId()).getBody().getDados();
                    registrar(rodada, cenario, ordem.id(), AcaoAgente.CANCELAMENTO, ordem.quantidadeRestante(),
                            ordem.preco(), ResultadoAtividade.CANCELADA, cancelamento.motivo());
                } catch (ResponseStatusException erro) {
                    registrar(rodada, cenario, cancelamento.ordemId(), AcaoAgente.CANCELAMENTO, null, null,
                            ResultadoAtividade.RECUSADA, cancelamento.motivo() + " (recusada: " + erro.getReason() + ")");
                }
            }
        }
    }

    private void registrar(Rodada rodada, CenarioMercado cenario, Long ordemId, AcaoAgente acao, Integer quantidade,
                           BigDecimal preco, ResultadoAtividade resultado, String motivo) {
        atividadeRepository.save(new AtividadeAgente(agenteRepository.getReferenceById(rodada.agenteId()),
                ativoRepository.getReferenceById(cenario.ativoId()), ordemId, acao, quantidade, preco, resultado, motivo));
        log.info("Agente {} {} {} {} x {} a {}: {}", rodada.perfil(), acao, cenario.codigoAtivo(), quantidade, preco,
                resultado, motivo);
    }

    private Agente buscar(Long id) {
        return agenteRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Agente não encontrado"));
    }

    private Agente criar(PerfilAgente perfil) {
        var email = "agente." + perfil.name().toLowerCase() + "@simulador.local";
        var usuario = usuarioRepository.findByEmail(email).orElseGet(() -> {
            var novo = new Usuario(perfil.getNome(), email, encoder.encode(UUID.randomUUID().toString()), TipoUsuario.AGENTE);
            novo.setSaldoCaixa(parametros.capitalInicial());
            return usuarioRepository.save(novo);
        });
        return agenteRepository.save(new Agente(usuario, perfil));
    }

    private void distribuirAcoes(Usuario usuario) {
        for (var ativo : ativoRepository.findAll()) {
            if (posicaoRepository.findByUsuarioIdAndAtivoId(usuario.getId(), ativo.getId()).isPresent()) {
                continue;
            }
            long livres = ativo.getQuantidadeTotal() - posicaoRepository.somarQuantidadeDoAtivo(ativo.getId());
            int quantidade = (int) Math.min(parametros.acoesIniciais(), livres);
            if (quantidade > 0) {
                var posicao = new Posicao(usuario, ativo);
                posicao.creditar(quantidade, ativo.getPrecoAtual());
                posicaoRepository.save(posicao);
            }
        }
    }

    private SimulacaoDTO.Response.Agente paraResponse(Agente agente) {
        var investidorId = agente.getUsuario().getId();
        int abertas = (int) ordemRepository.buscarDoInvestidor(investidorId, PageRequest.of(0, LIMITE_ORDENS)).stream()
                .filter(ordem -> ordem.getStatus() == StatusOrdem.PENDENTE).count();
        var ultima = atividadeRepository.findFirstByAgenteIdOrderByIdDesc(agente.getId())
                .map(AtividadeAgente::getCriadaEm).orElse(null);
        return AgentesUtil.paraResponse(agente, parametros.intervalo(agente.getPerfil()).toSeconds(), abertas,
                atividadeRepository.countByAgenteId(agente.getId()), ultima);
    }
}
