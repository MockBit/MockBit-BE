package com.example.mockbit.market.presentation.stream;

import com.example.mockbit.common.properties.CorsProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

/**
 * 시세 웹소켓 주소를 연다. 로그인은 확인하지 않고, 화면이 올라가는 출처에서 온 연결만 받는다.
 */
@Configuration
@RequiredArgsConstructor
public class MarketStreamWebSocketConfig implements WebSocketConfigurer {

    public static final String PATH = "/ws/market";

    private final MarketStreamHandler marketStreamHandler;
    private final CorsProperties corsProperties;

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(marketStreamHandler, PATH)
                .setAllowedOrigins(corsProperties.allowedOriginsOrDefault());
    }
}
