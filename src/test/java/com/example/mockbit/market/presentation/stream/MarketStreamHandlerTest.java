package com.example.mockbit.market.presentation.stream;

import com.example.mockbit.support.MutableClock;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

import java.io.IOException;
import java.util.List;

import static com.example.mockbit.market.presentation.stream.StreamTestSupport.openSession;
import static com.example.mockbit.market.presentation.stream.StreamTestSupport.orderBook;
import static com.example.mockbit.market.presentation.stream.StreamTestSupport.received;
import static com.example.mockbit.market.presentation.stream.StreamTestSupport.receivedTypes;
import static com.example.mockbit.market.presentation.stream.StreamTestSupport.ticker;
import static com.example.mockbit.market.presentation.stream.StreamTestSupport.trade;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class MarketStreamHandlerTest {

    private static final int MAX_CONNECTIONS = 2;

    private final MarketStreamBroadcaster broadcaster = new MarketStreamBroadcaster(new MutableClock(StreamTestSupport.AT));
    private final MarketStreamHandler handler = new MarketStreamHandler(broadcaster, MAX_CONNECTIONS);

    private WebSocketSession connect(String id) {
        WebSocketSession session = openSession(id);
        handler.afterConnectionEstablished(session);
        return session;
    }

    private void send(WebSocketSession session, String payload) throws Exception {
        handler.handleMessage(session, new TextMessage(payload));
    }

    private JsonNode lastMessage(WebSocketSession session) {
        List<JsonNode> messages = received(session);
        return messages.get(messages.size() - 1);
    }

    @Test
    void 구독을_요청하면_확인을_받고_그_뒤의_시세를_받는다() throws Exception {
        WebSocketSession session = connect("s1");

        send(session, "{\"action\":\"subscribe\",\"symbol\":\"BTC\",\"channels\":[\"ticker\",\"trade\",\"orderbook\"]}");
        broadcaster.onTicker(ticker("66831000"));
        broadcaster.onTrade(trade("66831000", "0.1"));
        broadcaster.onOrderBook(orderBook("66875000", "66831000"));
        broadcaster.flush();

        assertThat(receivedTypes(session)).containsExactlyInAnyOrder("subscribed", "trade", "ticker", "orderbook");
        assertThat(received(session).get(0).path("type").asText()).isEqualTo("subscribed");
        assertThat(received(session).get(0).path("channels")).extracting(JsonNode::asText)
                .containsExactly("ticker", "trade", "orderbook");
    }

    @Test
    void 종목_기호와_채널_이름은_대소문자를_가리지_않는다() throws Exception {
        WebSocketSession session = connect("s1");

        send(session, "{\"action\":\"subscribe\",\"symbol\":\"btc\",\"channels\":[\"Ticker\"]}");

        assertThat(lastMessage(session).path("type").asText()).isEqualTo("subscribed");
        assertThat(lastMessage(session).path("symbol").asText()).isEqualTo("BTC");
    }

    @Test
    void 채널을_빼고_해지하면_그_종목의_구독을_모두_해지한다() throws Exception {
        WebSocketSession session = connect("s1");
        send(session, "{\"action\":\"subscribe\",\"symbol\":\"BTC\",\"channels\":[\"ticker\",\"trade\"]}");

        send(session, "{\"action\":\"unsubscribe\",\"symbol\":\"BTC\"}");
        broadcaster.onTicker(ticker("66831000"));
        broadcaster.onTrade(trade("66831000", "0.1"));
        broadcaster.flush();

        assertThat(receivedTypes(session)).containsExactly("subscribed", "unsubscribed");
        assertThat(lastMessage(session).path("channels")).extracting(JsonNode::asText)
                .containsExactly("ticker", "trade", "orderbook");
    }

    @Test
    void 고른_채널만_해지한다() throws Exception {
        WebSocketSession session = connect("s1");
        send(session, "{\"action\":\"subscribe\",\"symbol\":\"BTC\",\"channels\":[\"ticker\",\"trade\"]}");

        send(session, "{\"action\":\"unsubscribe\",\"symbol\":\"BTC\",\"channels\":[\"trade\"]}");
        broadcaster.onTicker(ticker("66831000"));
        broadcaster.onTrade(trade("66831000", "0.1"));
        broadcaster.flush();

        assertThat(receivedTypes(session)).containsExactly("subscribed", "unsubscribed", "ticker");
    }

    @Test
    void ping에는_pong으로_답한다() throws Exception {
        WebSocketSession session = connect("s1");

        send(session, "{\"action\":\"ping\"}");

        assertThat(receivedTypes(session)).containsExactly("pong");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "이건 JSON이 아니다",
            "null",
            "[]",
            "{}",
            "{\"action\":\"buy\",\"symbol\":\"BTC\"}",
            "{\"action\":\"subscribe\",\"symbol\":\"BTC\"}",
            "{\"action\":\"subscribe\",\"symbol\":\"BTC\",\"channels\":[]}",
            "{\"action\":\"subscribe\",\"symbol\":\"BTC\",\"channels\":[\"candle\"]}",
            "{\"action\":\"subscribe\",\"symbol\":\"BTC\",\"channels\":\"ticker\"}",
            "{\"action\":\"subscribe\",\"channels\":[\"ticker\"]}",
            "{\"action\":\"subscribe\",\"symbol\":\" \",\"channels\":[\"ticker\"]}",
            "{\"action\":\"unsubscribe\"}",
            "{\"action\":\"unsubscribe\",\"symbol\":\"BTC\",\"channels\":[\"nope\"]}"
    })
    void 읽을_수_없는_요청에는_오류로_답하고_연결은_그대로_둔다(String payload) throws Exception {
        WebSocketSession session = connect("s1");

        send(session, payload);

        assertThat(receivedTypes(session)).containsExactly("error");
        assertThat(lastMessage(session).path("errorCode").asText()).isEqualTo("INVALID_STREAM_REQUEST");
        assertThat(lastMessage(session).path("message").asText()).isNotBlank();
        verify(session, never()).close(any());
    }

    @Test
    void 모르는_종목을_구독하면_지원하지_않는_종목이라고_답한다() throws Exception {
        WebSocketSession session = connect("s1");

        send(session, "{\"action\":\"subscribe\",\"symbol\":\"NOPE\",\"channels\":[\"ticker\"]}");

        assertThat(lastMessage(session).path("type").asText()).isEqualTo("error");
        assertThat(lastMessage(session).path("errorCode").asText()).isEqualTo("UNSUPPORTED_MARKET");
    }

    @Test
    void 오류가_난_요청은_구독에_반영하지_않는다() throws Exception {
        WebSocketSession session = connect("s1");

        send(session, "{\"action\":\"subscribe\",\"symbol\":\"BTC\",\"channels\":[\"ticker\",\"candle\"]}");
        broadcaster.onTicker(ticker("66831000"));
        broadcaster.flush();

        assertThat(receivedTypes(session)).containsExactly("error");
    }

    @Test
    void 연결이_닫히면_구독을_지운다() throws Exception {
        WebSocketSession session = connect("s1");
        send(session, "{\"action\":\"subscribe\",\"symbol\":\"BTC\",\"channels\":[\"ticker\"]}");

        handler.afterConnectionClosed(session, CloseStatus.GOING_AWAY);
        broadcaster.onTicker(ticker("66831000"));
        broadcaster.flush();

        assertThat(receivedTypes(session)).containsExactly("subscribed");
        assertThat(handler.connectionCount()).isZero();
    }

    @Test
    void 연결_수가_한도에_닿으면_새_연결을_받지_않는다() throws Exception {
        connect("s1");
        connect("s2");

        WebSocketSession third = connect("s3");

        verify(third).close(CloseStatus.SERVICE_OVERLOAD);
        assertThat(handler.connectionCount()).isEqualTo(MAX_CONNECTIONS);

        // 받지 않은 연결이 보낸 요청은 무시한다.
        send(third, "{\"action\":\"subscribe\",\"symbol\":\"BTC\",\"channels\":[\"ticker\"]}");
        assertThat(received(third)).isEmpty();
    }

    @Test
    void 닫힌_연결의_자리는_새_연결이_쓸_수_있다() throws Exception {
        WebSocketSession first = connect("s1");
        connect("s2");
        handler.afterConnectionClosed(first, CloseStatus.NORMAL);

        WebSocketSession third = connect("s3");

        verify(third, never()).close(any());
        assertThat(handler.connectionCount()).isEqualTo(MAX_CONNECTIONS);
    }

    @Test
    void 화면이_보낼_수_있는_메시지_크기를_제한한다() {
        WebSocketSession session = connect("s1");

        verify(session).setTextMessageSizeLimit(MarketStreamHandler.MAX_REQUEST_BYTES);
    }

    @Test
    void 통신_오류가_난_연결은_닫는다() throws Exception {
        WebSocketSession session = connect("s1");

        handler.handleTransportError(session, new IOException("Connection reset"));

        verify(session).close(CloseStatus.SERVER_ERROR);
    }
}
