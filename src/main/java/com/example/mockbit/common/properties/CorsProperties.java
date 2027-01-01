package com.example.mockbit.common.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("cors")
public record CorsProperties(
        Long maxAge,
        String[] allowedOrigins
) {

    private static final String[] DEFAULT_ALLOWED_ORIGINS = {"http://localhost:3000"};

    /** 웹소켓 연결을 받을 출처. 설정이 없으면 HTTP API의 CORS와 같은 기본값을 쓴다. */
    public String[] allowedOriginsOrDefault() {
        return allowedOrigins == null || allowedOrigins.length == 0 ? DEFAULT_ALLOWED_ORIGINS.clone() : allowedOrigins;
    }
}
