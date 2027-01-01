package com.example.mockbit.common.websocket;

import com.example.mockbit.common.infrastructure.kafka.KafkaProducerService;
import com.example.mockbit.common.infrastructure.websocket.UpbitPriceFeed;
import com.example.mockbit.common.infrastructure.websocket.UpbitWebSocketHandler;
import com.example.mockbit.support.MutableClock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.socket.BinaryMessage;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.client.WebSocketClient;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 시세 연결이 끊기거나 멈췄을 때 다시 이어지는지 확인한다.
 * 실제 스케줄러 대신 watch()를 직접 부르고, 시간은 시계를 돌려 흘려보낸다.
 */
class UpbitPriceFeedTest {

    private static final String URL = "wss://example.test/ws";
    private static final Duration TICK = Duration.ofSeconds(2);

    private final MutableClock clock = new MutableClock(Instant.parse("2027-01-01T03:44:00Z"));
    private final KafkaProducerService kafka = mock(KafkaProducerService.class);
    private final FakeClient client = new FakeClient();
    private UpbitWebSocketHandler handler;
    private UpbitPriceFeed feed;

    /** 연결 요청을 모아 두었다가 테스트가 성공·실패를 정하게 하는 가짜 웹소켓 클라이언트 */
    private static class FakeClient implements WebSocketClient {
        final List<CompletableFuture<WebSocketSession>> attempts = new ArrayList<>();
        RuntimeException failOnExecute;

        @Override
        public CompletableFuture<WebSocketSession> execute(WebSocketHandler handler, String uriTemplate, Object... uriVars) {
            if (failOnExecute != null) {
                throw failOnExecute;
            }
            CompletableFuture<WebSocketSession> attempt = new CompletableFuture<>();
            attempts.add(attempt);
            return attempt;
        }

        @Override
        public CompletableFuture<WebSocketSession> execute(
                WebSocketHandler handler, org.springframework.web.socket.WebSocketHttpHeaders headers, java.net.URI uri) {
            return execute(handler, uri.toString());
        }
    }

    @BeforeEach
    void setUp() {
        handler = new UpbitWebSocketHandler(kafka, clock);
        ReflectionTestUtils.setField(handler, "priceTopic", "mockbit");
        feed = ReflectionTestUtils.invokeMethod(this, "newFeed");
    }

    @SuppressWarnings("unused")
    private UpbitPriceFeed newFeed() throws Exception {
        var constructor = UpbitPriceFeed.class.getDeclaredConstructor(
                UpbitWebSocketHandler.class, WebSocketClient.class, java.time.Clock.class, String.class);
        constructor.setAccessible(true);
        return constructor.newInstance(handler, client, clock, URL);
    }

    private void watch() {
        ReflectionTestUtils.invokeMethod(feed, "watch");
    }

    /** 시간을 흘려보내며 2초마다 한 번씩 살핀다. */
    private void watchFor(Duration duration) {
        for (Duration passed = Duration.ZERO; passed.compareTo(duration) < 0; passed = passed.plus(TICK)) {
            clock.advance(TICK);
            watch();
        }
    }

    private WebSocketSession openSession() {
        WebSocketSession session = mock(WebSocketSession.class);
        lenient().when(session.isOpen()).thenReturn(true);
        return session;
    }

    /** 마지막 연결 시도를 성공시킨다. */
    private WebSocketSession succeedLastAttempt() {
        WebSocketSession session = openSession();
        handler.afterConnectionEstablished(session);
        client.attempts.get(client.attempts.size() - 1).complete(session);
        return session;
    }

    private void receiveTick(WebSocketSession session) throws Exception {
        handler.handleMessage(session, new BinaryMessage(
                "{\"type\":\"ticker\",\"code\":\"KRW-BTC\",\"trade_price\":66883000}".getBytes(StandardCharsets.UTF_8)));
    }

    /** 서버가 요청에 답하는 살아 있는 연결: 현재가를 다시 요청받으면 곧바로 시세를 하나 보낸다. */
    private WebSocketSession succeedLastAttemptWithLiveServer() throws Exception {
        WebSocketSession session = succeedLastAttempt();
        org.mockito.Mockito.doAnswer(invocation -> {
            receiveTick(session);
            return null;
        }).when(session).sendMessage(any());
        return session;
    }

    @Test
    void 처음_살필_때_연결한다() {
        watch();

        assertThat(client.attempts).hasSize(1);
    }

    @Test
    void 연결을_맺는_중에는_또_연결하지_않는다() {
        watch();
        watchFor(Duration.ofSeconds(8));

        assertThat(client.attempts).hasSize(1);
    }

    @Test
    void 연결이_10초_안에_맺어지지_않으면_그만두고_다시_연결한다() {
        watch();
        watchFor(Duration.ofSeconds(10));

        assertThat(client.attempts).hasSize(2);
        assertThat(client.attempts.get(0)).isCancelled();
    }

    @Test
    void 연결에_실패하면_될_때까지_간격을_늘려_가며_다시_연결한다() {
        List<Long> attemptedAt = new ArrayList<>();
        long start = clock.millis();
        watch();
        for (int second = 0; second < 60; second += 2) {
            int before = client.attempts.size();
            if (!client.attempts.isEmpty()) {
                client.attempts.get(before - 1).completeExceptionally(new IOException("Connection refused"));
            }
            clock.advance(TICK);
            watch();
            if (client.attempts.size() > before) {
                attemptedAt.add((clock.millis() - start) / 1000);
            }
        }

        // 2초, 4초, 8초, 그다음부터는 10초 간격. 예전처럼 한 번 실패하고 그만두지 않는다.
        assertThat(attemptedAt).containsExactly(2L, 6L, 14L, 24L, 34L, 44L, 54L);
    }

    @Test
    void 연결_요청_자체가_예외를_던져도_살피기를_멈추지_않고_다시_연결한다() {
        client.failOnExecute = new IllegalStateException("no network");
        assertThatCode(this::watch).doesNotThrowAnyException();

        client.failOnExecute = null;
        watchFor(Duration.ofSeconds(2));

        assertThat(client.attempts).hasSize(1);
    }

    @Test
    void 연결이_끊기면_다시_연결한다() throws Exception {
        watch();
        WebSocketSession session = succeedLastAttemptWithLiveServer();
        watchFor(Duration.ofMinutes(1));
        assertThat(client.attempts).hasSize(1);

        // 새벽에 업비트 쪽에서 연결이 끊겼다(Connection reset).
        when(session.isOpen()).thenReturn(false);
        handler.afterConnectionClosed(session, CloseStatus.NO_CLOSE_FRAME);
        watchFor(TICK);

        assertThat(client.attempts).hasSize(2);
        succeedLastAttemptWithLiveServer();
        watchFor(Duration.ofMinutes(1));
        assertThat(client.attempts).hasSize(2);
        assertThat(handler.isConnected()).isTrue();
    }

    @Test
    void 연결돼_있는_동안_10초마다_현재가를_다시_요청한다() throws Exception {
        watch();
        WebSocketSession session = succeedLastAttemptWithLiveServer();

        watchFor(Duration.ofSeconds(60));

        // 연결 직후의 구독 1번 + 10초마다 6번
        verify(session, times(7)).sendMessage(any(TextMessage.class));
        verify(session, never()).close(any());
        assertThat(client.attempts).hasSize(1);
    }

    @Test
    void 연결은_열려_있는데_25초_넘게_아무것도_오지_않으면_닫고_다시_연결한다() throws Exception {
        watch();
        WebSocketSession session = succeedLastAttempt();   // 요청을 보내도 답이 없는 죽은 연결

        watchFor(Duration.ofSeconds(24));
        verify(session, never()).close(any());
        assertThat(client.attempts).hasSize(1);

        watchFor(Duration.ofSeconds(2));

        verify(session).close(CloseStatus.GOING_AWAY);
        assertThat(client.attempts).hasSize(2);
    }

    @Test
    void 시세가_뜸해도_요청에_답이_오는_연결은_끊지_않는다() throws Exception {
        watch();
        WebSocketSession session = succeedLastAttemptWithLiveServer();

        watchFor(Duration.ofMinutes(10));

        verify(session, never()).close(any());
        assertThat(client.attempts).hasSize(1);
    }

    @Test
    void 현재가를_다시_요청하지_못한_연결은_닫고_다시_연결한다() throws Exception {
        watch();
        WebSocketSession session = succeedLastAttempt();
        doThrow(new IOException("broken pipe")).when(session).sendMessage(any());

        watchFor(Duration.ofSeconds(12));

        verify(session).close(CloseStatus.GOING_AWAY);
        assertThat(client.attempts).hasSize(2);
    }

    @Test
    void 받은_시세는_다시_연결한_뒤에도_토픽에_올린다() throws Exception {
        watch();
        WebSocketSession first = succeedLastAttempt();
        when(first.isOpen()).thenReturn(false);
        handler.afterConnectionClosed(first, CloseStatus.NO_CLOSE_FRAME);
        watchFor(TICK);
        WebSocketSession second = succeedLastAttempt();

        receiveTick(second);

        verify(kafka).sendMessage(anyString(), org.mockito.ArgumentMatchers.eq("BTC"), org.mockito.ArgumentMatchers.eq("66883000"));
    }
}
