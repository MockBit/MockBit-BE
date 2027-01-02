package com.example.mockbit.common.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("cors")
public record CorsProperties(
        Long maxAge,
        String[] allowedOrigins
) {

    private static final String[] DEFAULT_ALLOWED_ORIGINS = {"http://localhost:3000"};

    /** HTTP API(CORS)와 웹소켓이 요청을 받을 출처. 설정이 없으면 로컬 개발 화면의 주소를 쓴다. */
    public String[] allowedOriginsOrDefault() {
        return allowedOrigins == null || allowedOrigins.length == 0 ? DEFAULT_ALLOWED_ORIGINS.clone() : allowedOrigins;
    }
}
