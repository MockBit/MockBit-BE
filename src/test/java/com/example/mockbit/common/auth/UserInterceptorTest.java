package com.example.mockbit.common.auth;

import com.example.mockbit.common.auth.application.AuthService;
import com.example.mockbit.common.auth.infrastructure.AuthenticationExtractor;
import com.example.mockbit.common.auth.infrastructure.UserInterceptor;
import com.example.mockbit.common.exception.AuthenticationException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class UserInterceptorTest {

    private AuthService authService;
    private UserInterceptor interceptor;
    private final MockHttpServletResponse response = new MockHttpServletResponse();

    @BeforeEach
    void setUp() {
        authService = mock(AuthService.class);
        when(authService.getTokenName()).thenReturn("accessToken");
        interceptor = new UserInterceptor(authService, new AuthenticationExtractor());
    }

    private MockHttpServletRequest requestWith(String token) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/market/orders/buy");
        if (token != null) {
            request.setCookies(new Cookie("accessToken", token));
        }
        return request;
    }

    @Test
    void 로그인한_요청은_통과시키고_사용자_번호를_요청에_적는다() throws Exception {
        when(authService.findUserIdByJWT("token")).thenReturn(7L);
        MockHttpServletRequest request = requestWith("token");

        assertThat(interceptor.preHandle(request, response, new Object())).isTrue();
        assertThat(request.getAttribute("loginUserId")).isEqualTo(7L);
    }

    @Test
    void 쿠키가_없으면_로그인이_필요하다고_답한다() {
        assertThatThrownBy(() -> interceptor.preHandle(requestWith(null), response, new Object()))
                .isInstanceOf(AuthenticationException.class)
                .extracting("errorCode").isEqualTo(MockbitErrorCode.ONLY_FOR_MEMBER);
    }

    @Test
    void 토큰이_틀렸으면_로그인이_필요하다고_답한다() {
        when(authService.findUserIdByJWT("broken")).thenThrow(new AuthenticationException(MockbitErrorCode.TOKEN_NOT_VALID));

        assertThatThrownBy(() -> interceptor.preHandle(requestWith("broken"), response, new Object()))
                .isInstanceOf(AuthenticationException.class)
                .extracting("errorCode").isEqualTo(MockbitErrorCode.ONLY_FOR_MEMBER);
    }

    @Test
    void 끊긴_로그인은_다시_로그인하라고_안내할_수_있게_그대로_알린다() {
        when(authService.findUserIdByJWT("expired"))
                .thenThrow(new AuthenticationException(MockbitErrorCode.LOGIN_SESSION_EXPIRED));
        MockHttpServletRequest request = requestWith("expired");

        assertThatThrownBy(() -> interceptor.preHandle(request, response, new Object()))
                .isInstanceOf(AuthenticationException.class)
                .extracting("errorCode").isEqualTo(MockbitErrorCode.LOGIN_SESSION_EXPIRED);
        assertThat(request.getAttribute("loginUserId")).isNull();
    }

    @Test
    void 미리_보내는_OPTIONS_요청은_토큰을_보지_않고_통과시킨다() throws Exception {
        MockHttpServletRequest preflight = new MockHttpServletRequest("OPTIONS", "/api/market/orders/buy");

        assertThat(interceptor.preHandle(preflight, response, new Object())).isTrue();
        verify(authService, never()).findUserIdByJWT(any());
    }
}
