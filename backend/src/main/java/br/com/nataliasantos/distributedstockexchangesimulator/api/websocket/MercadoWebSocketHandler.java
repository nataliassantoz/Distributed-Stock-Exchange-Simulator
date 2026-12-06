package br.com.nataliasantos.distributedstockexchangesimulator.api.websocket;

import br.com.nataliasantos.distributedstockexchangesimulator.api.dto.mercado.EventoMercadoDTO;
import br.com.nataliasantos.distributedstockexchangesimulator.core.enums.EtapaOrdem;
import br.com.nataliasantos.distributedstockexchangesimulator.core.enums.MotivoDesconexao;
import br.com.nataliasantos.distributedstockexchangesimulator.core.observabilidade.MetricasMercado;
import br.com.nataliasantos.distributedstockexchangesimulator.core.observabilidade.RastroOrdem;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.session.Session;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.conexoes.ConexoesService;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.conexoes.ParametrosConexoes;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.conexoes.utils.ConexoesUtil;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.mercado.EventoEconomicoDisparado;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.mercado.MercadoAtualizado;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.mercado.OrdemAtualizada;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.mercado.OrdemRecusada;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.repository.usuario.UsuarioRepository;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.session.impl.SessionServiceImpl;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.PingMessage;
import org.springframework.web.socket.PongMessage;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import org.springframework.web.socket.server.support.HttpSessionHandshakeInterceptor;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
@Slf4j
public class MercadoWebSocketHandler extends TextWebSocketHandler {
    static final CloseStatus SEM_RESPOSTA = new CloseStatus(4000, "Sem resposta ao heartbeat");

    public record Presenca(Long investidorId, String nome, Instant entrouEm) {}

    private final SessionServiceImpl sessoes;
    private final ConexoesService conexoesService;
    private final ParametrosConexoes parametros;
    private final JsonMapper json;
    private final RastroOrdem rastro;
    private final MetricasMercado metricas;
    private final UsuarioRepository usuarios;
    private final ConcurrentMap<String, WebSocketSession> conexoes = new ConcurrentHashMap<>();
    private final ConcurrentMap<String, Instant> ultimoSinal = new ConcurrentHashMap<>();
    private final ConcurrentMap<Long, Presenca> sala = new ConcurrentHashMap<>();
    private final AtomicLong sequenciaMercado = new AtomicLong();
    private final ScheduledExecutorService heartbeat = Executors.newSingleThreadScheduledExecutor(
            Thread.ofPlatform().name("heartbeat-ws").daemon().factory());

    @PostConstruct
    public void registrarMetricas() {
        metricas.observar(MetricasMercado.CONEXOES, "Conexões WebSocket abertas", this::conexoesAbertas);
        metricas.observar(MetricasMercado.INVESTIDORES, "Investidores com ao menos uma conexão aberta",
                this::investidoresConectados);
    }

    @EventListener(ApplicationReadyEvent.class)
    public void iniciarMonitoramento() {
        conexoesService.encerrarAbertas(MotivoDesconexao.REINICIO_SERVIDOR);
        long intervalo = parametros.intervaloHeartbeat().toMillis();
        heartbeat.scheduleWithFixedDelay(this::verificarConexoes, intervalo, intervalo, TimeUnit.MILLISECONDS);
    }

    @PreDestroy
    public void encerrarMonitoramento() {
        heartbeat.shutdownNow();
        for (var conexao : List.copyOf(conexoes.values())) {
            registrarEncerramento(conexao.getId(), MotivoDesconexao.REINICIO_SERVIDOR, CloseStatus.SERVICE_RESTARTED);
        }
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession conexao) {
        conexoes.put(conexao.getId(), new ConcurrentWebSocketSessionDecorator(conexao, 5_000, 16_384));
        ultimoSinal.put(conexao.getId(), Instant.now());
        var investidor = idInvestidor(conexao);
        if (investidor != null) {
            try {
                conexoesService.registrarAbertura(investidor, idSessao(conexao), conexao.getId());
            } catch (RuntimeException erro) {
                log.warn("Não foi possível registrar a conexão {}", conexao.getId(), erro);
            }
            registrarEntrada(investidor);
        }
        notificarInvestidoresConectados();
    }

    @Override
    protected void handlePongMessage(WebSocketSession conexao, PongMessage mensagem) {
        ultimoSinal.put(conexao.getId(), Instant.now());
    }

    @Override
    protected void handleTextMessage(WebSocketSession conexao, TextMessage mensagem) {
        ultimoSinal.put(conexao.getId(), Instant.now());
    }

    @Override
    public void afterConnectionClosed(WebSocketSession conexao, CloseStatus status) {
        ultimoSinal.remove(conexao.getId());
        var motivo = ConexoesUtil.motivo(status.getCode());
        registrarEncerramento(conexao.getId(), motivo, status);
        if (conexoes.remove(conexao.getId()) != null) {
            aposRemover(conexao, motivo);
        }
    }

    @Override
    public void handleTransportError(WebSocketSession conexao, Throwable erro) {
        if (erro instanceof IOException) {
            registrarEncerramento(conexao.getId(), MotivoDesconexao.QUEDA_DE_REDE, CloseStatus.NO_CLOSE_FRAME);
            encerrar(conexao, CloseStatus.SERVER_ERROR, MotivoDesconexao.QUEDA_DE_REDE);
            return;
        }
        log.warn("Erro na conexão WebSocket {}", conexao.getId(), erro);
        encerrar(conexao, CloseStatus.SERVER_ERROR, MotivoDesconexao.ERRO);
    }

    public int conexoesAbertas() {
        return conexoes.size();
    }

    public long investidoresConectados() {
        return conexoes.values().stream()
                .map(this::idInvestidor)
                .filter(Objects::nonNull)
                .distinct()
                .count();
    }

    void verificarConexoes() {
        var limite = Instant.now().minus(parametros.toleranciaHeartbeat());
        for (var conexao : List.copyOf(conexoes.values())) {
            var sinal = ultimoSinal.get(conexao.getId());
            if (sinal != null && sinal.isBefore(limite)) {
                encerrar(conexao, SEM_RESPOSTA, MotivoDesconexao.SEM_RESPOSTA);
                continue;
            }
            try {
                conexao.sendMessage(new PingMessage());
            } catch (IOException | RuntimeException erro) {
                encerrar(conexao, CloseStatus.SERVER_ERROR, MotivoDesconexao.QUEDA_DE_REDE);
            }
        }
    }

    @TransactionalEventListener
    public void notificar(MercadoAtualizado evento) {
        if (conexoes.isEmpty()) {
            return;
        }
        var mensagem = new EventoMercadoDTO.MercadoAtualizado("MERCADO_ATUALIZADO",
                sequenciaMercado.incrementAndGet(), evento.ativoId(), evento.codigoAtivo(), evento.precoAtual(),
                Instant.now());
        metricas.notificacao("mercado", enviar(conexoesAtivas(), mensagem));
    }

    @TransactionalEventListener
    public void notificar(OrdemAtualizada evento) {
        var destino = conexoesAtivas().stream()
                .filter(conexao -> Objects.equals(idInvestidor(conexao), evento.investidorId()))
                .toList();
        if (destino.isEmpty()) {
            rastro.registrar(EtapaOrdem.CLIENTS_NOTIFIED, evento.rastreio(), evento.ordemId(), evento.investidorId(),
                    evento.codigoAtivo(), RastroOrdem.detalhes("status", evento.status(), "conexoes", 0,
                            "entregue", false, "observacao", "investidor desconectado; estado disponível na reconexão"));
            return;
        }
        var mensagem = new EventoMercadoDTO.OrdemAtualizada("ORDEM_ATUALIZADA", evento.ordemId(),
                evento.ativoId(), evento.codigoAtivo(), evento.tipo(), evento.status(), evento.quantidade(),
                evento.quantidadeRestante(), evento.quantidadeExecutadaAgora(), evento.precoExecucao(),
                Instant.now());
        int entregues = enviar(destino, mensagem);
        metricas.notificacao("ordem", entregues);
        rastro.registrar(EtapaOrdem.CLIENTS_NOTIFIED, evento.rastreio(), evento.ordemId(), evento.investidorId(),
                evento.codigoAtivo(), RastroOrdem.detalhes("status", evento.status(),
                        "quantidadeExecutadaAgora", evento.quantidadeExecutadaAgora(), "conexoes", destino.size(),
                        "entregues", entregues, "entregue", entregues > 0));
    }

    @TransactionalEventListener
    public void notificar(EventoEconomicoDisparado evento) {
        if (conexoes.isEmpty()) {
            return;
        }
        enviar(conexoesAtivas(), new EventoMercadoDTO.EventoEconomico("EVENTO_ECONOMICO", evento.eventoId(),
                evento.ativoId(), evento.codigoAtivo(), evento.variacaoPercentual(), evento.descricao(),
                evento.precoReferenciaAnterior(), evento.precoReferencia(), Instant.now()));
    }

    private void notificarInvestidoresConectados() {
        var quantidade = investidoresConectados();
        enviar(List.copyOf(conexoes.values()),
                new EventoMercadoDTO.InvestidoresConectados("INVESTIDORES_CONECTADOS", quantidade));
    }

    private List<WebSocketSession> conexoesAtivas() {
        var sessoesAtivas = sessoes.listarAtivas().stream()
                .map(Session::idSessao).collect(Collectors.toSet());
        return conexoes.values().stream()
                .filter(conexao -> {
                    if (sessoesAtivas.contains(idSessao(conexao))) {
                        return true;
                    }
                    encerrar(conexao, CloseStatus.POLICY_VIOLATION, MotivoDesconexao.SESSAO_INVALIDA);
                    return false;
                })
                .toList();
    }

    private int enviar(List<WebSocketSession> destino, Object evento) {
        var mensagem = new TextMessage(json.writeValueAsString(evento));
        int entregues = 0;
        for (var conexao : destino) {
            try {
                conexao.sendMessage(mensagem);
                entregues++;
            } catch (IOException | RuntimeException erro) {
                log.debug("Falha ao notificar conexão WebSocket {}", conexao.getId(), erro);
                encerrar(conexao, CloseStatus.SERVER_ERROR, MotivoDesconexao.QUEDA_DE_REDE);
            }
        }
        return entregues;
    }

    private Long idInvestidor(WebSocketSession conexao) {
        var principal = conexao.getPrincipal();
        if (principal == null) {
            return null;
        }
        try {
            return Long.valueOf(principal.getName());
        } catch (NumberFormatException erro) {
            return null;
        }
    }

    private String idSessao(WebSocketSession conexao) {
        var id = conexao.getAttributes().get(HttpSessionHandshakeInterceptor.HTTP_SESSION_ID_ATTR_NAME);
        return id == null ? null : id.toString();
    }

    private void registrarEncerramento(String conexaoId, MotivoDesconexao motivo, CloseStatus status) {
        try {
            conexoesService.registrarEncerramento(conexaoId, motivo, status.getCode());
        } catch (RuntimeException erro) {
            log.warn("Não foi possível registrar o encerramento da conexão {}", conexaoId, erro);
        }
    }

    private void encerrar(WebSocketSession conexao, CloseStatus status, MotivoDesconexao motivo) {
        var registrada = conexoes.remove(conexao.getId());
        ultimoSinal.remove(conexao.getId());
        registrarEncerramento(conexao.getId(), motivo, status);
        try {
            conexao.close(status);
        } catch (IOException | RuntimeException erro) {
            log.debug("Falha ao fechar conexão WebSocket {}", conexao.getId(), erro);
        }
        if (registrada != null) {
            aposRemover(conexao, motivo);
        }
    }

    public List<Presenca> participantes() {
        return sala.values().stream().sorted(Comparator.comparing(Presenca::entrouEm)).toList();
    }

    @EventListener
    public void notificar(OrdemRecusada evento) {
        var destino = conexoes.values().stream()
                .filter(conexao -> Objects.equals(idInvestidor(conexao), evento.investidorId()))
                .toList();
        if (destino.isEmpty()) {
            return;
        }
        metricas.notificacao("ordem", enviar(destino, new EventoMercadoDTO.OrdemRecusada("ORDEM_RECUSADA",
                evento.ativoId(), evento.tipo(), evento.quantidade(), evento.preco(), evento.status(), evento.motivo(),
                evento.rastreio(), Instant.now())));
    }

    private void registrarEntrada(Long investidor) {
        var nova = new Presenca(investidor, nomeDe(investidor), Instant.now());
        if (sala.putIfAbsent(investidor, nova) == null) {
            enviar(List.copyOf(conexoes.values()), new EventoMercadoDTO.SalaMercado("SALA_MERCADO", "ENTRADA",
                    investidor, nova.nome(), null, sala.size(), nova.entrouEm()));
        }
    }

    private void aposRemover(WebSocketSession conexao, MotivoDesconexao motivo) {
        notificarInvestidoresConectados();
        var investidor = idInvestidor(conexao);
        if (investidor == null || conexoes.values().stream().anyMatch(outra -> investidor.equals(idInvestidor(outra)))) {
            return;
        }
        var saiu = sala.remove(investidor);
        if (saiu != null) {
            enviar(List.copyOf(conexoes.values()), new EventoMercadoDTO.SalaMercado("SALA_MERCADO", "SAIDA",
                    investidor, saiu.nome(), motivo.name(), sala.size(), Instant.now()));
        }
    }

    private String nomeDe(Long investidor) {
        try {
            return usuarios.findById(investidor).map(usuario -> usuario.getNome()).orElse("Investidor " + investidor);
        } catch (RuntimeException erro) {
            log.debug("Não foi possível obter o nome do investidor {}", investidor, erro);
            return "Investidor " + investidor;
        }
    }
}
