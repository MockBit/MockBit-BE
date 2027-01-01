package com.example.mockbit.common.websocket;

import com.example.mockbit.common.infrastructure.kafka.KafkaProducerService;
import com.example.mockbit.common.infrastructure.websocket.UpbitWebSocketHandler;
import com.example.mockbit.market.domain.Market;
import com.example.mockbit.support.MutableClock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.socket.BinaryMessage;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class UpbitWebSocketHandlerTest {

    private static final String TOPIC = "mockbit";

    @Mock
    private KafkaProducerService kafkaProducerService;

    @Mock
    private WebSocketSession session;

    private final MutableClock clock = new MutableClock(Instant.parse("2027-01-01T09:00:00Z"));

    private UpbitWebSocketHandler handler;

    @BeforeEach
    void setUp() {
        handler = new UpbitWebSocketHandler(kafkaProducerService, clock);
        ReflectionTestUtils.setField(handler, "priceTopic", TOPIC);
    }

    private void receive(String json) throws Exception {
        handler.handleMessage(session, new BinaryMessage(json.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void 연결되면_모든_거래_종목의_체결가를_구독한다() throws Exception {
        handler.afterConnectionEstablished(session);

        ArgumentCaptor<TextMessage> sent = ArgumentCaptor.forClass(TextMessage.class);
        verify(session).sendMessage(sent.capture());
        String payload = sent.getValue().getPayload();
        assertThat(payload).contains("\"type\":\"ticker\"");
        for (Market market : Market.values()) {
            assertThat(payload).contains("\"" + market.getUpbitCode() + "\"");
        }
    }

    @Test
    void 체결가는_종목_기호를_키로_시세_토픽에_올린다() throws Exception {
        receive("{\"type\":\"ticker\",\"code\":\"KRW-BTC\",\"trade_price\":1.45123E8}");

        verify(kafkaProducerService).sendMessage(TOPIC, "BTC", "145123000");
    }

    @Test
    void 거래하지_않는_종목이나_가격이_없는_메시지는_올리지_않는다() throws Exception {
        receive("{\"type\":\"ticker\",\"code\":\"KRW-NOPE\",\"trade_price\":100}");
        receive("{\"type\":\"ticker\",\"code\":\"KRW-BTC\"}");
        receive("{\"status\":\"UP\"}");

        verifyNoInteractions(kafkaProducerService);
    }

    private void connect() {
        lenient().when(session.isOpen()).thenReturn(true);
        handler.afterConnectionEstablished(session);
    }

    @Test
    void 연결되기_전에는_연결돼_있지_않다() {
        assertThat(handler.isConnected()).isFalse();
        assertThat(handler.silentFor()).isEqualTo(Duration.ZERO);
        assertThat(handler.requestCurrentPrices()).isFalse();
    }

    @Test
    void 연결된_뒤_아무것도_받지_못한_시간을_알려_준다() throws Exception {
        connect();
        clock.advance(Duration.ofSeconds(7));
        assertThat(handler.isConnected()).isTrue();
        assertThat(handler.silentFor()).isEqualTo(Duration.ofSeconds(7));

        receive("{\"type\":\"ticker\",\"code\":\"KRW-BTC\",\"trade_price\":100}");
        clock.advance(Duration.ofSeconds(2));

        assertThat(handler.silentFor()).isEqualTo(Duration.ofSeconds(2));
    }

    @Test
    void 거래하지_않는_종목의_메시지도_연결이_살아_있다는_신호다() throws Exception {
        connect();
        clock.advance(Duration.ofSeconds(20));

        receive("{\"type\":\"ticker\",\"code\":\"KRW-NOPE\",\"trade_price\":100}");

        assertThat(handler.silentFor()).isEqualTo(Duration.ZERO);
    }

    @Test
    void 현재가를_다시_요청하면_구독_메시지를_다시_보낸다() throws Exception {
        connect();

        assertThat(handler.requestCurrentPrices()).isTrue();

        ArgumentCaptor<TextMessage> sent = ArgumentCaptor.forClass(TextMessage.class);
        verify(session, times(2)).sendMessage(sent.capture());
        assertThat(sent.getAllValues().get(1).getPayload()).contains("\"type\":\"ticker\"").contains("KRW-BTC");
    }

    @Test
    void 현재가를_다시_요청하지_못하면_그_연결을_닫는다() throws Exception {
        connect();
        doThrow(new IOException("broken pipe")).when(session).sendMessage(any());

        assertThat(handler.requestCurrentPrices()).isFalse();

        verify(session).close(CloseStatus.GOING_AWAY);
        assertThat(handler.isConnected()).isFalse();
    }

    @Test
    void 구독_요청을_보내지_못한_연결은_닫는다() throws Exception {
        lenient().when(session.isOpen()).thenReturn(true);
        doThrow(new IOException("broken pipe")).when(session).sendMessage(any());

        handler.afterConnectionEstablished(session);

        verify(session).close(CloseStatus.GOING_AWAY);
        assertThat(handler.isConnected()).isFalse();
    }

    @Test
    void 연결이_끊기면_기다리거나_직접_다시_연결하지_않고_끊긴_것만_기억한다() {
        // 예전에는 여기서 5초를 자고 한 번만 다시 연결했다. 그 잠이 깨지면 다시 연결하지 않아 시세가 영영 멈췄다.
        connect();
        Thread.currentThread().interrupt();
        try {
            handler.afterConnectionClosed(session, CloseStatus.NO_CLOSE_FRAME);

            assertThat(Thread.currentThread().isInterrupted()).isTrue();
        } finally {
            Thread.interrupted();
        }
        assertThat(handler.isConnected()).isFalse();
    }

    @Test
    void 예전_연결이_닫혔다는_알림은_새_연결을_지우지_않는다() {
        WebSocketSession old = org.mockito.Mockito.mock(WebSocketSession.class);
        handler.afterConnectionEstablished(old);
        connect();

        handler.afterConnectionClosed(old, CloseStatus.GOING_AWAY);

        assertThat(handler.isConnected()).isTrue();
    }

    @Test
    void 통신_오류가_나면_그_연결을_닫는다() throws Exception {
        connect();

        handler.handleTransportError(session, new IOException("Connection reset"));

        verify(session).close(CloseStatus.GOING_AWAY);
        assertThat(handler.isConnected()).isFalse();
    }

    @Test
    void 연결을_끊으면_닫고_잊는다() throws Exception {
        connect();

        handler.disconnect();

        verify(session).close(CloseStatus.GOING_AWAY);
        assertThat(handler.isConnected()).isFalse();
        handler.disconnect();
        verify(session, times(1)).close(any());
        verify(kafkaProducerService, never()).sendMessage(any(), any(), any());
    }
}
