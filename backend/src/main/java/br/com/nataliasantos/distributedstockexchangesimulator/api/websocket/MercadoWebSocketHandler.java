package br.com.nataliasantos.distributedstockexchangesimulator.api.websocket;

import br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.session.Session;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.mercado.MercadoAtualizado;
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

import java.io.IOException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
@Slf4j
public class MercadoWebSocketHandler extends TextWebSocketHandler {
    private final SessionServiceImpl sessoes;
    private final ConcurrentMap<String, WebSocketSession> conexoes = new ConcurrentHashMap<>();

    @Override
    public void afterConnectionEstablished(WebSocketSession conexao) {
        conexoes.put(conexao.getId(), new ConcurrentWebSocketSessionDecorator(conexao, 5_000, 16_384));
    }

    @Override
    public void afterConnectionClosed(WebSocketSession conexao, CloseStatus status) {
        conexoes.remove(conexao.getId());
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

        var sessoesAtivas = sessoes.listarAtivas().stream()
                .map(Session::idSessao).collect(Collectors.toSet());
        var mensagem = new TextMessage("""
                {"tipo":"MERCADO_ATUALIZADO","ativoId":%d}
                """.formatted(evento.ativoId()).strip());

        for (var conexao : conexoes.values()) {
            var idSessao = conexao.getAttributes().get(HttpSessionHandshakeInterceptor.HTTP_SESSION_ID_ATTR_NAME);
            if (!sessoesAtivas.contains(idSessao)) {
                encerrar(conexao, CloseStatus.POLICY_VIOLATION);
                continue;
            }
            try {
                conexao.sendMessage(mensagem);
            } catch (IOException | RuntimeException erro) {
                log.debug("Falha ao notificar conexão WebSocket {}", conexao.getId(), erro);
                encerrar(conexao, CloseStatus.SERVER_ERROR);
            }
        }
    }

    private void encerrar(WebSocketSession conexao, CloseStatus status) {
        conexoes.remove(conexao.getId());
        try {
            conexao.close(status);
        } catch (IOException | RuntimeException erro) {
            log.debug("Falha ao fechar conexão WebSocket {}", conexao.getId(), erro);
        }
    }
}
