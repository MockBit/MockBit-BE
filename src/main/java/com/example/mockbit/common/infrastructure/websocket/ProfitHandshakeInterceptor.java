package com.example.mockbit.common.infrastructure.websocket;

import com.example.mockbit.common.auth.application.AuthService;
import com.example.mockbit.common.auth.application.LoginSession;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.server.HandshakeInterceptor;

import java.util.Map;

/**
 * WebSocket 연결을 로그인 쿠키로 확인한다. 주소에 적힌 userId는 믿지 않는다.
 * 로그인하지 않은 연결은 401로 거부하므로 다른 사람의 손익을 구독할 수 없다.
 */
@Component
@RequiredArgsConstructor
public class ProfitHandshakeInterceptor implements HandshakeInterceptor {

    public static final String USER_ID_ATTRIBUTE = "userId";
    /** 이 연결을 연 로그인 세션. 그 로그인이 끊기면 연결도 닫는다. */
    public static final String LOGIN_SESSION_ATTRIBUTE = "loginSessionId";

    private final AuthService authService;

    @Override
    public boolean beforeHandshake(ServerHttpRequest request, ServerHttpResponse response,
                                   WebSocketHandler wsHandler, Map<String, Object> attributes) {
        try {
            if (!(request instanceof ServletServerHttpRequest servletRequest)) {
                throw new IllegalStateException("지원하지 않는 요청 형식입니다.");
            }
            String token = authService.getTokenFromCookie(servletRequest.getServletRequest());
            LoginSession session = authService.findSession(token);
            attributes.put(USER_ID_ATTRIBUTE, String.valueOf(session.userId()));
            attributes.put(LOGIN_SESSION_ATTRIBUTE, session.sessionId());
            return true;
        } catch (Exception e) {
            response.setStatusCode(HttpStatus.UNAUTHORIZED);
            return false;
        }
    }

    @Override
    public void afterHandshake(ServerHttpRequest request, ServerHttpResponse response,
                               WebSocketHandler wsHandler, Exception exception) {
        // 할 일 없음
    }
}
