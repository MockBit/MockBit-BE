package com.example.mockbit.common.auth;

import com.example.mockbit.common.auth.application.AuthService;
import com.example.mockbit.common.auth.infrastructure.LoginRenewalInterceptor;
import com.example.mockbit.common.properties.CookieProperties;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.time.Duration;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class LoginRenewalInterceptorTest {

    private final CookieProperties cookieProperties =
            new CookieProperties(true, true, "localhost", "/", "None", Duration.ofDays(7));
    private AuthService authService;
    private LoginRenewalInterceptor interceptor;
    private MockHttpServletResponse response;

    @BeforeEach
    void setUp() {
        authService = mock(AuthService.class);
        when(authService.getTokenName()).thenReturn("accessToken");
        interceptor = new LoginRenewalInterceptor(authService, cookieProperties);
        response = new MockHttpServletResponse();
    }

    private MockHttpServletRequest request(String method, String token) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, "/api/users/status");
        if (token != null) {
            request.setCookies(new Cookie("theme", "dark"), new Cookie("accessToken", token));
        }
        return request;
    }

    @Test
    void 조회_요청의_토큰이_오래됐으면_새_토큰을_로그인_때와_같은_쿠키로_내려_준다() {
        when(authService.renewIfDue("old-token")).thenReturn(Optional.of("new-token"));

        boolean proceed = interceptor.preHandle(request("GET", "old-token"), response, new Object());

        assertThat(proceed).isTrue();
        String cookie = response.getHeader(HttpHeaders.SET_COOKIE);
        assertThat(cookie).startsWith("accessToken=new-token;")
                .contains("Max-Age=604800").contains("HttpOnly").contains("Secure")
                .contains("SameSite=None").contains("Path=/").contains("Domain=localhost");
    }

    @Test
    void 아직_바꿀_때가_아니면_쿠키를_내려_주지_않는다() {
        when(authService.renewIfDue("fresh-token")).thenReturn(Optional.empty());

        assertThat(interceptor.preHandle(request("GET", "fresh-token"), response, new Object())).isTrue();

        assertThat(response.getHeader(HttpHeaders.SET_COOKIE)).isNull();
    }

    @Test
    void 조회가_아닌_요청에서는_바꾸지_않는다() {
        // 로그아웃·탈퇴는 쿠키를 지우는 응답을 보낸다. 거기에 새 쿠키가 섞이면 안 된다.
        for (String method : new String[]{"POST", "PUT", "DELETE", "PATCH", "OPTIONS"}) {
            assertThat(interceptor.preHandle(request(method, "old-token"), response, new Object())).isTrue();
        }

        verify(authService, never()).renewIfDue(any());
        assertThat(response.getHeader(HttpHeaders.SET_COOKIE)).isNull();
    }

    @Test
    void 로그인_쿠키가_없는_요청은_그대로_지나간다() {
        assertThat(interceptor.preHandle(request("GET", null), response, new Object())).isTrue();

        verify(authService, never()).renewIfDue(any());
    }

    @Test
    void 바꾸다가_오류가_나도_요청은_그대로_처리한다() {
        when(authService.renewIfDue("old-token")).thenThrow(new IllegalStateException("redis down"));

        assertThat(interceptor.preHandle(request("GET", "old-token"), response, new Object())).isTrue();

        assertThat(response.getHeader(HttpHeaders.SET_COOKIE)).isNull();
    }
}
