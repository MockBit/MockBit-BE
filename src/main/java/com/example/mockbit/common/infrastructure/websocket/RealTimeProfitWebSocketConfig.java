package com.example.mockbit.common.infrastructure.websocket;

import com.example.mockbit.common.properties.CorsProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

@Configuration
@EnableWebSocket
@EnableConfigurationProperties(CorsProperties.class)
@RequiredArgsConstructor
public class RealTimeProfitWebSocketConfig implements WebSocketConfigurer {

    private final RealTimeProfitWebSocketHandler realTimeProfitWebSocketHandler;
    private final ProfitHandshakeInterceptor profitHandshakeInterceptor;
    private final CorsProperties corsProperties;

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(realTimeProfitWebSocketHandler, "/ws/profit")
                .addInterceptors(profitHandshakeInterceptor)
                .setAllowedOrigins(corsProperties.allowedOriginsOrDefault());
    }
}
