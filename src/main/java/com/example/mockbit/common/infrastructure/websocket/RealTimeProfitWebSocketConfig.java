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

    private static final String[] DEFAULT_ALLOWED_ORIGINS = {"http://localhost:3000"};

    private final RealTimeProfitWebSocketHandler realTimeProfitWebSocketHandler;
    private final ProfitHandshakeInterceptor profitHandshakeInterceptor;
    private final CorsProperties corsProperties;

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(realTimeProfitWebSocketHandler, "/ws/profit")
                .addInterceptors(profitHandshakeInterceptor)
                .setAllowedOrigins(allowedOrigins());
    }

    /** 화면이 올라가는 출처만 허용한다. 설정이 없으면 HTTP API의 CORS와 같은 기본값을 쓴다. */
    private String[] allowedOrigins() {
        String[] configured = corsProperties.allowedOrigins();
        return configured == null || configured.length == 0 ? DEFAULT_ALLOWED_ORIGINS : configured;
    }
}
