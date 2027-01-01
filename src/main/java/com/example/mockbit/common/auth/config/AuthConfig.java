package com.example.mockbit.common.auth.config;

import com.example.mockbit.common.auth.TokenProvider;
import com.example.mockbit.common.auth.application.AuthService;
import com.example.mockbit.common.auth.application.LoginSessionStore;
import com.example.mockbit.common.auth.application.VisitRecorder;
import com.example.mockbit.common.auth.infrastructure.AuthenticationExtractor;
import com.example.mockbit.common.auth.infrastructure.JwtTokenProvider;
import com.example.mockbit.common.properties.JwtProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

@RequiredArgsConstructor
@EnableConfigurationProperties({JwtProperties.class})
@Configuration
public class AuthConfig {

    private final JwtProperties jwtProperties;

    /**
     * 세션을 기억하는 기간은 토큰의 유효 기간과 같게 둔다.
     */
    @Bean
    public AuthService authService(
            LoginSessionStore loginSessionStore,
            ApplicationEventPublisher eventPublisher,
            ObjectProvider<VisitRecorder> visitRecorder
    ) {
        return new AuthService(
                tokenProvider(),
                loginSessionStore,
                Duration.ofMillis(jwtProperties.expireLength()),
                eventPublisher,
                visitRecorder.getIfAvailable(() -> userId -> {
                    // 방문 기록을 남길 곳이 없으면 남기지 않는다.
                }));
    }

    @Bean
    public TokenProvider tokenProvider() {
        return new JwtTokenProvider(jwtProperties);
    }

    @Bean
    public AuthenticationExtractor authenticationExtractor() {
        return new AuthenticationExtractor();
    }
}
