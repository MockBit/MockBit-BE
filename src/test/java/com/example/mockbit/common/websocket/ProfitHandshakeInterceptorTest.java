package com.example.mockbit.common.websocket;

import com.example.mockbit.common.auth.application.AuthService;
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
        when(authService.findUserIdByJWT("token")).thenReturn(7L);

        assertThat(handshake()).isTrue();
        assertThat(attributes).containsEntry(ProfitHandshakeInterceptor.USER_ID_ATTRIBUTE, "7");
    }

    @Test
    void 주소에_적은_userId는_무시하고_쿠키의_사용자를_쓴다() {
        servletRequest.setQueryString("userId=999");
        servletRequest.setParameter("userId", "999");
        when(authService.getTokenFromCookie(servletRequest)).thenReturn("token");
        when(authService.findUserIdByJWT("token")).thenReturn(7L);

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
        when(authService.findUserIdByJWT("broken")).thenThrow(new IllegalArgumentException("잘못된 토큰"));

        assertThat(handshake()).isFalse();
        assertThat(servletResponse.getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED.value());
    }
}
