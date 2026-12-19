package com.saferoute.common.config;

import com.saferoute.location.service.RecipientWebSocketHandler;
import com.saferoute.location.service.RecipientWebSocketHandshakeInterceptor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

import java.util.Arrays;

@Configuration
@EnableWebSocket
public class WebSocketConfig implements WebSocketConfigurer {

    private final RecipientWebSocketHandler handler;
    private final RecipientWebSocketHandshakeInterceptor handshakeInterceptor;
    private final String corsAllowedOrigins;

    public WebSocketConfig(
            RecipientWebSocketHandler handler,
            RecipientWebSocketHandshakeInterceptor handshakeInterceptor,
            @Value("${saferoute.security.cors-allowed-origins:http://localhost:5173}") String corsAllowedOrigins) {
        this.handler = handler;
        this.handshakeInterceptor = handshakeInterceptor;
        this.corsAllowedOrigins = corsAllowedOrigins;
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        String[] origins = Arrays.stream(corsAllowedOrigins.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toArray(String[]::new);
        registry.addHandler(handler, "/ws/recipient")
                .addInterceptors(handshakeInterceptor)
                .setAllowedOrigins(origins);
    }
}
