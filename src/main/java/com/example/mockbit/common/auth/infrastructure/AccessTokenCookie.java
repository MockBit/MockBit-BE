package com.example.mockbit.common.auth.infrastructure;

import com.example.mockbit.common.properties.CookieProperties;
import org.springframework.http.ResponseCookie;

/**
 * 로그인 토큰을 담는 쿠키. 로그인할 때와 토큰을 새것으로 바꿔 줄 때 같은 모양으로 내보낸다.
 */
public final class AccessTokenCookie {

    private AccessTokenCookie() {
    }

    public static ResponseCookie of(String name, String token, CookieProperties properties) {
        return base(name, token, properties)
                .maxAge(properties.maxAge())
                .build();
    }

    /** 브라우저가 쿠키를 지우게 하는 쿠키 */
    public static ResponseCookie expired(String name, CookieProperties properties) {
        return base(name, null, properties)
                .maxAge(0L)
                .build();
    }

    private static ResponseCookie.ResponseCookieBuilder base(String name, String token, CookieProperties properties) {
        return ResponseCookie.from(name, token)
                .httpOnly(properties.httpOnly())
                .secure(properties.secure())
                .domain(properties.domain())
                .path(properties.path())
                .sameSite(properties.sameSite());
    }
}
