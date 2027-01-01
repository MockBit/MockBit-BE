package com.example.mockbit.common.auth.infrastructure;

import com.example.mockbit.common.auth.application.AuthService;
import com.example.mockbit.common.properties.CookieProperties;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * 서비스를 쓰는 동안에는 로그인이 시간 때문에 끊기지 않게 한다.
 * 받은 지 오래된 로그인 토큰으로 조회 요청이 오면 새 토큰을 쿠키로 다시 내려 준다(AuthService.renewIfDue).
 * <p>
 * 조회(GET) 요청에서만 바꾼다. 로그아웃·탈퇴처럼 쿠키를 지우는 응답과 섞이지 않게 하기 위해서다.
 * 로그인하지 않았거나 토큰이 틀린 요청은 그대로 지나간다. 그 판단은 각 API가 한다.
 */
@Slf4j
@RequiredArgsConstructor
public class LoginRenewalInterceptor implements HandlerInterceptor {

    private final AuthService authService;
    private final CookieProperties cookieProperties;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (!"GET".equalsIgnoreCase(request.getMethod())) {
            return true;
        }
        try {
            String token = tokenOf(request);
            if (token != null) {
                authService.renewIfDue(token).ifPresent(renewed -> response.addHeader(
                        HttpHeaders.SET_COOKIE,
                        AccessTokenCookie.of(authService.getTokenName(), renewed, cookieProperties).toString()));
            }
        } catch (RuntimeException e) {
            // 토큰을 바꿔 주지 못해도 요청은 그대로 처리한다.
            log.warn("로그인 토큰을 새것으로 바꾸지 못했습니다. - Error: {}", e.getMessage());
        }
        return true;
    }

    private String tokenOf(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }
        for (Cookie cookie : cookies) {
            if (authService.getTokenName().equals(cookie.getName())) {
                return cookie.getValue();
            }
        }
        return null;
    }
}
