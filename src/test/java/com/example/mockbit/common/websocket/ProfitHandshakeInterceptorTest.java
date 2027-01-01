package com.example.mockbit.common.websocket;

import com.example.mockbit.common.auth.application.AuthService;
import com.example.mockbit.common.auth.application.LoginSession;
import com.example.mockbit.common.exception.AuthenticationException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.common.infrastructure.websocket.ProfitHandshakeInterceptor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.http.server.ServletServerHttpResponse;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.socket.WebSocketHandler;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProfitHandshakeInterceptorTest {

    @InjectMocks
    private ProfitHandshakeInterceptor interceptor;

    @Mock
    private AuthService authService;

    private final MockHttpServletRequest servletRequest = new MockHttpServletRequest();
    private final MockHttpServletResponse servletResponse = new MockHttpServletResponse();
    private final Map<String, Object> attributes = new HashMap<>();

    private boolean handshake() {
        return interceptor.beforeHandshake(
                new ServletServerHttpRequest(servletRequest), new ServletServerHttpResponse(servletResponse),
                mock(WebSocketHandler.class), attributes);
    }

    @Test
    void 로그인_쿠키가_맞으면_그_사용자로_연결한다() {
        when(authService.getTokenFromCookie(servletRequest)).thenReturn("token");
        when(authService.findSession("token")).thenReturn(new LoginSession(7L, "session-a"));

        assertThat(handshake()).isTrue();
        assertThat(attributes).containsEntry(ProfitHandshakeInterceptor.USER_ID_ATTRIBUTE, "7");
    }

    @Test
    void 연결에_그_연결을_연_로그인_세션을_적어_둔다() {
        when(authService.getTokenFromCookie(servletRequest)).thenReturn("token");
        when(authService.findSession("token")).thenReturn(new LoginSession(7L, "session-a"));

        handshake();

        assertThat(attributes).containsEntry(ProfitHandshakeInterceptor.LOGIN_SESSION_ATTRIBUTE, "session-a");
        assertThat(ProfitHandshakeInterceptor.LOGIN_SESSION_ATTRIBUTE).isEqualTo("loginSessionId");
    }

    @Test
    void 로그아웃했거나_끊긴_로그인의_토큰이면_401로_거부한다() {
        when(authService.getTokenFromCookie(servletRequest)).thenReturn("expired");
        when(authService.findSession("expired")).thenThrow(new AuthenticationException(MockbitErrorCode.LOGIN_SESSION_EXPIRED));

        assertThat(handshake()).isFalse();
        assertThat(servletResponse.getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED.value());
        assertThat(attributes).isEmpty();
    }

    @Test
    void 주소에_적은_userId는_무시하고_쿠키의_사용자를_쓴다() {
        servletRequest.setQueryString("userId=999");
        servletRequest.setParameter("userId", "999");
        when(authService.getTokenFromCookie(servletRequest)).thenReturn("token");
        when(authService.findSession("token")).thenReturn(new LoginSession(7L, "session-a"));

        handshake();

        assertThat(attributes).containsEntry(ProfitHandshakeInterceptor.USER_ID_ATTRIBUTE, "7");
    }

    @Test
    void 쿠키가_없으면_401로_거부한다() {
        when(authService.getTokenFromCookie(any())).thenThrow(new IllegalStateException("쿠키 없음"));

        assertThat(handshake()).isFalse();
        assertThat(servletResponse.getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED.value());
        assertThat(attributes).isEmpty();
    }

    @Test
    void 토큰이_잘못됐으면_401로_거부한다() {
        when(authService.getTokenFromCookie(servletRequest)).thenReturn("broken");
        when(authService.findSession("broken")).thenThrow(new AuthenticationException(MockbitErrorCode.TOKEN_NOT_VALID));

        assertThat(handshake()).isFalse();
        assertThat(servletResponse.getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED.value());
        assertThat(attributes).isEmpty();
    }
}
