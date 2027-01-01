package com.example.mockbit.market.presentation.stream;

import com.example.mockbit.market.domain.Market;
import com.example.mockbit.support.MutableClock;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketSession;

import java.io.IOException;
import java.time.Duration;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import static com.example.mockbit.market.presentation.stream.StreamTestSupport.openSession;
import static com.example.mockbit.market.presentation.stream.StreamTestSupport.orderBook;
import static com.example.mockbit.market.presentation.stream.StreamTestSupport.received;
import static com.example.mockbit.market.presentation.stream.StreamTestSupport.receivedTypes;
import static com.example.mockbit.market.presentation.stream.StreamTestSupport.ticker;
import static com.example.mockbit.market.presentation.stream.StreamTestSupport.trade;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 실제 스케줄러 대신 flush()를 직접 불러 확인한다.
 */
class MarketStreamBroadcasterTest {

    private static final Set<StreamChannel> ALL = EnumSet.allOf(StreamChannel.class);

    private final MutableClock clock = new MutableClock(StreamTestSupport.AT);
    private final MarketStreamBroadcaster broadcaster = new MarketStreamBroadcaster(clock);
    private final WebSocketSession session = openSession("s1");

    @Test
    void 구독하면_확인과_함께_기억해_둔_현재가와_호가를_바로_받는다() {
        broadcaster.onTicker(ticker("66831000"));
        broadcaster.onOrderBook(orderBook("66875000", "66831000"));
        broadcaster.onTrade(trade("66831000", "0.1"));

        broadcaster.subscribe(session, Market.BTC, ALL);

        List<JsonNode> messages = received(session);
        assertThat(receivedTypes(session)).containsExactly("subscribed", "ticker", "orderbook");
        assertThat(messages.get(0).path("channels")).extracting(JsonNode::asText).containsExactly("ticker", "trade", "orderbook");
        assertThat(messages.get(1).path("price").asLong()).isEqualTo(66831000L);
        assertThat(messages.get(2).path("asks").get(0).path("price").asLong()).isEqualTo(66875000L);
    }

    @Test
    void 아직_받은_시세가_없으면_구독_확인만_받는다() {
        broadcaster.subscribe(session, Market.BTC, ALL);

        assertThat(receivedTypes(session)).containsExactly("subscribed");
    }

    @Test
    void 구독한_종류의_값만_바로_받는다() {
        broadcaster.onTicker(ticker("66831000"));
        broadcaster.onOrderBook(orderBook("66875000", "66831000"));

        broadcaster.subscribe(session, Market.BTC, Set.of(StreamChannel.ORDER_BOOK));

        assertThat(receivedTypes(session)).containsExactly("subscribed", "orderbook");
    }

    @Test
    void 시세가_끊겨_오래된_값은_새로_구독한_화면에_보내지_않는다() {
        broadcaster.onTicker(ticker("66831000"));
        broadcaster.onOrderBook(orderBook("66875000", "66831000"));
        clock.advance(Duration.ofSeconds(31));

        broadcaster.subscribe(session, Market.BTC, ALL);

        assertThat(receivedTypes(session)).containsExactly("subscribed");
    }

    @Test
    void 현재가가_여러_번_바뀌어도_한_번에_마지막_값_하나만_보낸다() {
        broadcaster.subscribe(session, Market.BTC, Set.of(StreamChannel.TICKER));
        broadcaster.onTicker(ticker("66831000"));
        broadcaster.onTicker(ticker("66832000"));
        broadcaster.onTicker(ticker("66833000"));

        broadcaster.flush();

        List<JsonNode> messages = received(session);
        assertThat(receivedTypes(session)).containsExactly("subscribed", "ticker");
        assertThat(messages.get(1).path("price").asLong()).isEqualTo(66833000L);
    }

    @Test
    void 호가도_마지막_값_하나만_보낸다() {
        broadcaster.subscribe(session, Market.BTC, Set.of(StreamChannel.ORDER_BOOK));
        broadcaster.onOrderBook(orderBook("66875000", "66831000"));
        broadcaster.onOrderBook(orderBook("66876000", "66832000"));

        broadcaster.flush();

        List<JsonNode> messages = received(session);
        assertThat(receivedTypes(session)).containsExactly("subscribed", "orderbook");
        assertThat(messages.get(1).path("bids").get(0).path("price").asLong()).isEqualTo(66832000L);
    }

    @Test
    void 바뀐_것이_없으면_다시_보내지_않는다() {
        broadcaster.subscribe(session, Market.BTC, ALL);
        broadcaster.onTicker(ticker("66831000"));
        broadcaster.flush();

        broadcaster.flush();
        broadcaster.flush();

        assertThat(receivedTypes(session)).containsExactly("subscribed", "ticker");
    }

    @Test
    void 체결은_받은_순서대로_빠짐없이_보낸다() {
        broadcaster.subscribe(session, Market.BTC, Set.of(StreamChannel.TRADE));
        broadcaster.onTrade(trade("66831000", "0.1"));
        broadcaster.onTrade(trade("66832000", "0.2"));
        broadcaster.onTrade(trade("66832000", "0.2"));

        broadcaster.flush();

        List<JsonNode> messages = received(session);
        assertThat(receivedTypes(session)).containsExactly("subscribed", "trade", "trade", "trade");
        assertThat(messages.get(1).path("volume").asDouble()).isEqualTo(0.1);
        assertThat(messages.get(2).path("price").asLong()).isEqualTo(66832000L);
        assertThat(messages.get(3).path("volume").asDouble()).isEqualTo(0.2);
    }

    @Test
    void 보낸_체결은_다시_보내지_않는다() {
        broadcaster.subscribe(session, Market.BTC, Set.of(StreamChannel.TRADE));
        broadcaster.onTrade(trade("66831000", "0.1"));
        broadcaster.flush();

        broadcaster.flush();

        assertThat(receivedTypes(session)).containsExactly("subscribed", "trade");
    }

    @Test
    void 구독_전에_일어난_체결은_새_화면에_보내지_않는다() {
        // 차트는 캔들을 조회한 뒤 체결을 더해 간다. 이미 캔들에 들어간 옛 체결을 보내면 거래량이 두 번 더해진다.
        broadcaster.onTrade(trade("66831000", "0.1"));

        broadcaster.subscribe(session, Market.BTC, Set.of(StreamChannel.TRADE));
        broadcaster.flush();

        assertThat(receivedTypes(session)).containsExactly("subscribed");
    }

    @Test
    void 구독하지_않은_종류는_받지_않는다() {
        broadcaster.subscribe(session, Market.BTC, Set.of(StreamChannel.TICKER));
        broadcaster.onTicker(ticker("66831000"));
        broadcaster.onOrderBook(orderBook("66875000", "66831000"));
        broadcaster.onTrade(trade("66831000", "0.1"));

        broadcaster.flush();

        assertThat(receivedTypes(session)).containsExactly("subscribed", "ticker");
    }

    @Test
    void 구독한_화면_모두에게_보낸다() {
        WebSocketSession other = openSession("s2");
        broadcaster.subscribe(session, Market.BTC, Set.of(StreamChannel.TICKER));
        broadcaster.subscribe(other, Market.BTC, Set.of(StreamChannel.TICKER, StreamChannel.TRADE));
        broadcaster.onTicker(ticker("66831000"));
        broadcaster.onTrade(trade("66831000", "0.1"));

        broadcaster.flush();

        assertThat(receivedTypes(session)).containsExactly("subscribed", "ticker");
        assertThat(receivedTypes(other)).containsExactly("subscribed", "trade", "ticker");
    }

    @Test
    void 구독을_더하면_이미_있던_구독은_그대로다() {
        broadcaster.subscribe(session, Market.BTC, Set.of(StreamChannel.TICKER));
        broadcaster.subscribe(session, Market.BTC, Set.of(StreamChannel.TRADE));
        broadcaster.onTicker(ticker("66831000"));
        broadcaster.onTrade(trade("66831000", "0.1"));

        broadcaster.flush();

        assertThat(receivedTypes(session)).containsExactly("subscribed", "subscribed", "trade", "ticker");
    }

    @Test
    void 해지한_종류는_더_받지_않는다() {
        broadcaster.subscribe(session, Market.BTC, ALL);
        broadcaster.unsubscribe(session, Market.BTC, Set.of(StreamChannel.ORDER_BOOK, StreamChannel.TRADE));
        broadcaster.onTicker(ticker("66831000"));
        broadcaster.onOrderBook(orderBook("66875000", "66831000"));
        broadcaster.onTrade(trade("66831000", "0.1"));

        broadcaster.flush();

        List<JsonNode> messages = received(session);
        assertThat(receivedTypes(session)).containsExactly("subscribed", "unsubscribed", "ticker");
        assertThat(messages.get(1).path("channels")).extracting(JsonNode::asText).containsExactly("trade", "orderbook");
    }

    @Test
    void 지운_세션에는_더_보내지_않는다() {
        broadcaster.subscribe(session, Market.BTC, ALL);
        broadcaster.remove(session);
        broadcaster.onTicker(ticker("66831000"));
        broadcaster.onTrade(trade("66831000", "0.1"));

        broadcaster.flush();

        assertThat(receivedTypes(session)).containsExactly("subscribed");
    }

    @Test
    void 보내지_못한_연결은_닫고_다른_화면에는_계속_보낸다() throws Exception {
        WebSocketSession broken = openSession("broken");
        broadcaster.subscribe(broken, Market.BTC, Set.of(StreamChannel.TICKER));
        broadcaster.subscribe(session, Market.BTC, Set.of(StreamChannel.TICKER));
        doThrow(new IOException("Broken pipe")).when(broken).sendMessage(any());
        broadcaster.onTicker(ticker("66831000"));

        broadcaster.flush();

        verify(broken).close(CloseStatus.SESSION_NOT_RELIABLE);
        assertThat(receivedTypes(session)).containsExactly("subscribed", "ticker");

        // 닫은 연결은 구독에서 빠져 다음부터는 보내려 하지 않는다.
        int attempts = received(broken).size();
        broadcaster.onTicker(ticker("66832000"));
        broadcaster.flush();

        assertThat(received(broken)).hasSize(attempts);
        assertThat(receivedTypes(session)).containsExactly("subscribed", "ticker", "ticker");
    }

    @Test
    void 이미_닫힌_연결에는_보내지_않고_구독에서_뺀다() throws Exception {
        broadcaster.subscribe(session, Market.BTC, Set.of(StreamChannel.TICKER));
        when(session.isOpen()).thenReturn(false);
        broadcaster.onTicker(ticker("66831000"));

        broadcaster.flush();

        assertThat(receivedTypes(session)).containsExactly("subscribed");
        verify(session, never()).close(any());
    }

    @Test
    void 보내다_어떤_오류가_나도_다음_전송은_이어진다() throws Exception {
        broadcaster.subscribe(session, Market.BTC, Set.of(StreamChannel.TICKER));
        when(session.isOpen()).thenThrow(new IllegalStateException("예상하지 못한 오류")).thenReturn(true);
        broadcaster.onTicker(ticker("66831000"));

        assertThatCode(broadcaster::flush).doesNotThrowAnyException();

        broadcaster.onTicker(ticker("66832000"));
        broadcaster.flush();

        assertThat(received(session)).last().satisfies(message -> assertThat(message.path("price").asLong()).isEqualTo(66832000L));
    }

    @Test
    void 구독한_화면이_없는_체결은_쌓아_두지_않는다() {
        for (int i = 0; i < MarketStreamBroadcaster.MAX_PENDING_TRADES + 10; i++) {
            broadcaster.onTrade(trade("66831000", "0.1"));
        }

        broadcaster.subscribe(session, Market.BTC, Set.of(StreamChannel.TRADE));
        broadcaster.flush();

        assertThat(receivedTypes(session)).containsExactly("subscribed");
    }

    @Test
    void 보내지_못하고_쌓인_체결이_한도를_넘으면_새_체결을_버린다() {
        broadcaster.subscribe(session, Market.BTC, Set.of(StreamChannel.TRADE));
        for (int i = 0; i < MarketStreamBroadcaster.MAX_PENDING_TRADES + 10; i++) {
            broadcaster.onTrade(trade("66831000", "0.1"));
        }

        broadcaster.flush();

        assertThat(received(session)).hasSize(1 + MarketStreamBroadcaster.MAX_PENDING_TRADES);
    }
}
