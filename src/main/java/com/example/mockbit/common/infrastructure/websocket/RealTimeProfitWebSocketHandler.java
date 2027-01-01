package com.example.mockbit.common.infrastructure.websocket;

import com.example.mockbit.common.auth.application.LoginSessionsExpiredEvent;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 로그인한 사용자에게 수익률(PROFIT)과 체결·청산 알림(NOTIFICATION)을 보낸다.
 * 사용자는 연결할 때 로그인 쿠키로 확인한다(ProfitHandshakeInterceptor). 한 사용자가 여러 탭을 열 수 있다.
 */
@Slf4j
@Component
public class RealTimeProfitWebSocketHandler extends TextWebSocketHandler {

    private static final int SEND_TIME_LIMIT_MS = 5_000;
    private static final int SEND_BUFFER_LIMIT_BYTES = 64 * 1024;

    /** userId → (세션 ID → 세션). 시세 스레드와 요청 스레드가 함께 보내므로 세션은 동시 전송을 막는 래퍼로 감싼다. */
    private final Map<String, Map<String, WebSocketSession>> sessions = new ConcurrentHashMap<>();
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        String userId = userIdOf(session);
        if (userId == null) {
            closeQuietly(session);
            return;
        }
        sessions.computeIfAbsent(userId, key -> new ConcurrentHashMap<>())
                .put(session.getId(), new ConcurrentWebSocketSessionDecorator(session, SEND_TIME_LIMIT_MS, SEND_BUFFER_LIMIT_BYTES));
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        String userId = userIdOf(session);
        if (userId == null) {
            return;
        }
        sessions.computeIfPresent(userId, (key, userSessions) -> {
            userSessions.remove(session.getId());
            return userSessions.isEmpty() ? null : userSessions;
        });
    }

    /**
     * 로그아웃했거나 비밀번호 변경·탈퇴로 끊긴 로그인이 열어 둔 연결을 닫는다. 같은 사용자의 다른 로그인 연결은 그대로 둔다.
     */
    @EventListener
    public void closeConnectionsOf(LoginSessionsExpiredEvent event) {
        Map<String, WebSocketSession> userSessions = sessions.get(String.valueOf(event.userId()));
        if (userSessions == null) {
            return;
        }
        for (WebSocketSession session : userSessions.values()) {
            Object loginSessionId = session.getAttributes().get(ProfitHandshakeInterceptor.LOGIN_SESSION_ATTRIBUTE);
            if (loginSessionId != null && event.sessionIds().contains(loginSessionId.toString())) {
                closeQuietly(session);
            }
        }
    }

    public void sendProfitUpdate(String userId, ProfitUpdate profitUpdate) throws Exception {
        send(userId, profitUpdate);
    }

    public void sendNotification(Long userId, TradeNotification notification) {
        try {
            send(String.valueOf(userId), notification);
        } catch (Exception e) {
            log.error("알림 전송 실패 - User: {}, Error: {}", userId, e.getMessage());
        }
    }

    public int connectionCount(String userId) {
        Map<String, WebSocketSession> userSessions = sessions.get(userId);
        return userSessions == null ? 0 : userSessions.size();
    }

    private void send(String userId, Object payload) throws Exception {
        Map<String, WebSocketSession> userSessions = sessions.get(userId);
        if (userSessions == null || userSessions.isEmpty()) {
            return;
        }
        TextMessage message = new TextMessage(objectMapper.writeValueAsString(payload));
        for (WebSocketSession session : userSessions.values()) {
            if (!session.isOpen()) {
                continue;
            }
            try {
                session.sendMessage(message);
            } catch (Exception e) {
                // 한 탭의 전송 실패가 다른 탭 전송을 막지 않게 한다.
                log.warn("WebSocket 전송 실패 - User: {}, Session: {}, Error: {}", userId, session.getId(), e.getMessage());
            }
        }
    }

    private String userIdOf(WebSocketSession session) {
        Object userId = session.getAttributes().get(ProfitHandshakeInterceptor.USER_ID_ATTRIBUTE);
        return userId == null ? null : userId.toString();
    }

    private void closeQuietly(WebSocketSession session) {
        try {
            session.close(CloseStatus.POLICY_VIOLATION);
        } catch (Exception ignored) {
            // 이미 닫힌 연결
        }
    }
}
