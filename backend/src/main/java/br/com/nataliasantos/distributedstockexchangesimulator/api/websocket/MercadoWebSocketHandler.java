package br.com.nataliasantos.distributedstockexchangesimulator.api.websocket;

import br.com.nataliasantos.distributedstockexchangesimulator.api.dto.mercado.EventoMercadoDTO;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.session.Session;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.mercado.EventoEconomicoDisparado;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.mercado.MercadoAtualizado;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.mercado.OrdemAtualizada;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.session.impl.SessionServiceImpl;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import org.springframework.web.socket.server.support.HttpSessionHandshakeInterceptor;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
@Slf4j
public class MercadoWebSocketHandler extends TextWebSocketHandler {
    private final SessionServiceImpl sessoes;
    private final JsonMapper json;
    private final ConcurrentMap<String, WebSocketSession> conexoes = new ConcurrentHashMap<>();
    private final AtomicLong sequenciaMercado = new AtomicLong();

    @Override
    public void afterConnectionEstablished(WebSocketSession conexao) {
        conexoes.put(conexao.getId(), new ConcurrentWebSocketSessionDecorator(conexao, 5_000, 16_384));
        notificarInvestidoresConectados();
    }

    @Override
    public void afterConnectionClosed(WebSocketSession conexao, CloseStatus status) {
        if (conexoes.remove(conexao.getId()) != null) {
            notificarInvestidoresConectados();
        }
    }

    @Override
    public void handleTransportError(WebSocketSession conexao, Throwable erro) {
        encerrar(conexao, CloseStatus.SERVER_ERROR);
    }

    @TransactionalEventListener
    public void notificar(MercadoAtualizado evento) {
        if (conexoes.isEmpty()) {
            return;
        }
        var mensagem = new EventoMercadoDTO.MercadoAtualizado("MERCADO_ATUALIZADO",
                sequenciaMercado.incrementAndGet(), evento.ativoId(), evento.codigoAtivo(), evento.precoAtual(),
                Instant.now());
        enviar(conexoesAtivas(), mensagem);
    }

    @TransactionalEventListener
    public void notificar(OrdemAtualizada evento) {
        var destino = conexoesAtivas().stream()
                .filter(conexao -> Objects.equals(idInvestidor(conexao), evento.investidorId()))
                .toList();
        if (destino.isEmpty()) {
            return;
        }
        var mensagem = new EventoMercadoDTO.OrdemAtualizada("ORDEM_ATUALIZADA", evento.ordemId(),
                evento.ativoId(), evento.codigoAtivo(), evento.tipo(), evento.status(), evento.quantidade(),
                evento.quantidadeRestante(), evento.quantidadeExecutadaAgora(), evento.precoExecucao(),
                Instant.now());
        enviar(destino, mensagem);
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
        var quantidade = conexoes.values().stream()
                .map(this::idInvestidor)
                .filter(Objects::nonNull)
                .distinct()
                .count();
        enviar(List.copyOf(conexoes.values()),
                new EventoMercadoDTO.InvestidoresConectados("INVESTIDORES_CONECTADOS", quantidade));
    }

    private List<WebSocketSession> conexoesAtivas() {
        var sessoesAtivas = sessoes.listarAtivas().stream()
                .map(Session::idSessao).collect(Collectors.toSet());
        return conexoes.values().stream()
                .filter(conexao -> {
                    var idSessao = conexao.getAttributes().get(HttpSessionHandshakeInterceptor.HTTP_SESSION_ID_ATTR_NAME);
                    if (sessoesAtivas.contains(idSessao)) {
                        return true;
                    }
                    encerrar(conexao, CloseStatus.POLICY_VIOLATION);
                    return false;
                })
                .toList();
    }

    private void enviar(List<WebSocketSession> destino, Object evento) {
        var mensagem = new TextMessage(json.writeValueAsString(evento));
        for (var conexao : destino) {
            try {
                conexao.sendMessage(mensagem);
            } catch (IOException | RuntimeException erro) {
                log.debug("Falha ao notificar conexão WebSocket {}", conexao.getId(), erro);
                encerrar(conexao, CloseStatus.SERVER_ERROR);
            }
        }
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

    private void encerrar(WebSocketSession conexao, CloseStatus status) {
        var registrada = conexoes.remove(conexao.getId());
        try {
            conexao.close(status);
        } catch (IOException | RuntimeException erro) {
            log.debug("Falha ao fechar conexão WebSocket {}", conexao.getId(), erro);
        }
        if (registrada != null) {
            notificarInvestidoresConectados();
        }
    }
}
