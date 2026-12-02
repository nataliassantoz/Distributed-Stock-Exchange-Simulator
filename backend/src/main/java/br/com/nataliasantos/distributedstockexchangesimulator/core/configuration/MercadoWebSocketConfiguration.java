package br.com.nataliasantos.distributedstockexchangesimulator.core.configuration;

import br.com.nataliasantos.distributedstockexchangesimulator.api.websocket.MercadoWebSocketHandler;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;
import org.springframework.web.socket.server.support.HttpSessionHandshakeInterceptor;

import java.util.List;

@Configuration
@EnableWebSocket
@RequiredArgsConstructor
public class MercadoWebSocketConfiguration implements WebSocketConfigurer {
    private final MercadoWebSocketHandler handler;

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(handler, "/ws/mercado")
                .addInterceptors(new HttpSessionHandshakeInterceptor(List.of()));
    }
}
