package com.example.mockbit.common.websocket;

import com.example.mockbit.common.infrastructure.websocket.ProfitHandshakeInterceptor;
import com.example.mockbit.common.infrastructure.websocket.ProfitUpdate;
import com.example.mockbit.common.infrastructure.websocket.RealTimeProfitWebSocketHandler;
import com.example.mockbit.common.infrastructure.websocket.TradeNotification;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketMessage;
import org.springframework.web.socket.WebSocketSession;

import java.io.IOException;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RealTimeProfitWebSocketHandlerTest {

    private final RealTimeProfitWebSocketHandler handler = new RealTimeProfitWebSocketHandler();
    private final ObjectMapper objectMapper = new ObjectMapper();

    private WebSocketSession session(String sessionId, String userId) {
        WebSocketSession session = mock(WebSocketSession.class);
        Map<String, Object> attributes = new HashMap<>();
        if (userId != null) {
            attributes.put(ProfitHandshakeInterceptor.USER_ID_ATTRIBUTE, userId);
        }
        when(session.getAttributes()).thenReturn(attributes);
        when(session.getId()).thenReturn(sessionId);
        when(session.isOpen()).thenReturn(true);
        return session;
    }

    private JsonNode sentTo(WebSocketSession session) throws Exception {
        @SuppressWarnings("unchecked")
        ArgumentCaptor<WebSocketMessage<?>> captor = ArgumentCaptor.forClass(WebSocketMessage.class);
        verify(session).sendMessage(captor.capture());
        return objectMapper.readTree(((TextMessage) captor.getValue()).getPayload());
    }

    private ProfitUpdate profitUpdate() {
        ProfitUpdate update = new ProfitUpdate();
        update.setUserId(1L);
        update.setPosition("LONG");
        update.setProfitAmount(new BigDecimal("500000"));
        update.setMarginRatio(new BigDecimal("2.67"));
        return update;
    }

    @Test
    void 수익률_메시지는_PROFIT_유형으로_보낸다() throws Exception {
        WebSocketSession session = session("s1", "1");
        handler.afterConnectionEstablished(session);

        handler.sendProfitUpdate("1", profitUpdate());

        JsonNode message = sentTo(session);
        assertThat(message.get("type").asText()).isEqualTo("PROFIT");
        assertThat(message.get("position").asText()).isEqualTo("LONG");
        assertThat(message.get("profitAmount").asInt()).isEqualTo(500000);
        assertThat(message.get("marginRatio").asDouble()).isEqualTo(2.67);
        assertThat(message.get("takeProfitPrice").isNull()).isTrue();
    }

    @Test
    void 알림은_NOTIFICATION_유형으로_보낸다() throws Exception {
        WebSocketSession session = session("s1", "1");
        handler.afterConnectionEstablished(session);

        handler.sendNotification(1L, TradeNotification.of("LIQUIDATION", "포지션이 강제 청산되었습니다.", null));

        JsonNode message = sentTo(session);
        assertThat(message.get("type").asText()).isEqualTo("NOTIFICATION");
        assertThat(message.get("event").asText()).isEqualTo("LIQUIDATION");
        assertThat(message.get("message").asText()).isEqualTo("포지션이 강제 청산되었습니다.");
        assertThat(message.get("trade").isNull()).isTrue();
    }

    @Test
    void 같은_사용자가_탭을_여러_개_열면_모두에게_보낸다() throws Exception {
        WebSocketSession first = session("s1", "1");
        WebSocketSession second = session("s2", "1");
        handler.afterConnectionEstablished(first);
        handler.afterConnectionEstablished(second);

        handler.sendProfitUpdate("1", profitUpdate());

        assertThat(handler.connectionCount("1")).isEqualTo(2);
        verify(first).sendMessage(any());
        verify(second).sendMessage(any());
    }

    @Test
    void 다른_사용자에게는_보내지_않는다() throws Exception {
        WebSocketSession mine = session("s1", "1");
        WebSocketSession others = session("s2", "2");
        handler.afterConnectionEstablished(mine);
        handler.afterConnectionEstablished(others);

        handler.sendProfitUpdate("1", profitUpdate());

        verify(mine).sendMessage(any());
        verify(others, never()).sendMessage(any());
    }

    @Test
    void 탭_하나를_닫아도_남은_탭은_계속_받는다() throws Exception {
        WebSocketSession first = session("s1", "1");
        WebSocketSession second = session("s2", "1");
        handler.afterConnectionEstablished(first);
        handler.afterConnectionEstablished(second);

        handler.afterConnectionClosed(first, CloseStatus.NORMAL);
        handler.sendProfitUpdate("1", profitUpdate());

        assertThat(handler.connectionCount("1")).isEqualTo(1);
        verify(first, never()).sendMessage(any());
        verify(second).sendMessage(any());
    }

    @Test
    void 모든_탭을_닫으면_보낼_곳이_없다() throws Exception {
        WebSocketSession session = session("s1", "1");
        handler.afterConnectionEstablished(session);
        handler.afterConnectionClosed(session, CloseStatus.NORMAL);

        handler.sendProfitUpdate("1", profitUpdate());

        assertThat(handler.connectionCount("1")).isZero();
        verify(session, never()).sendMessage(any());
    }

    @Test
    void 한_탭의_전송_실패가_다른_탭_전송을_막지_않는다() throws Exception {
        WebSocketSession broken = session("s1", "1");
        WebSocketSession fine = session("s2", "1");
        doThrow(new IOException("끊긴 연결")).when(broken).sendMessage(any());
        handler.afterConnectionEstablished(broken);
        handler.afterConnectionEstablished(fine);

        handler.sendProfitUpdate("1", profitUpdate());

        verify(fine).sendMessage(any());
    }

    @Test
    void 사용자를_확인하지_못한_연결은_받지_않고_닫는다() throws Exception {
        WebSocketSession anonymous = session("s1", null);

        handler.afterConnectionEstablished(anonymous);

        verify(anonymous).close(CloseStatus.POLICY_VIOLATION);
        assertThat(handler.connectionCount("null")).isZero();
    }

    @Test
    void 알림_전송에_실패해도_예외를_던지지_않는다() throws Exception {
        WebSocketSession broken = session("s1", "1");
        doThrow(new IOException("끊긴 연결")).when(broken).sendMessage(any());
        handler.afterConnectionEstablished(broken);

        handler.sendNotification(1L, TradeNotification.of("LIMIT_FILLED", "체결", null));
    }
}
