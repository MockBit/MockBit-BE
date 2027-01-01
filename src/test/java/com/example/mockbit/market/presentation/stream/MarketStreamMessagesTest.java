package com.example.mockbit.market.presentation.stream;

import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.market.domain.Market;
import com.example.mockbit.market.domain.MarketTicker;
import com.example.mockbit.market.domain.MarketTrade;
import com.example.mockbit.market.domain.OrderBookSnapshot;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.EnumSet;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class MarketStreamMessagesTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    private JsonNode read(String json) throws Exception {
        return objectMapper.readTree(json);
    }

    @Test
    void 현재가_메시지() throws Exception {
        String json = MarketStreamMessages.ticker(StreamTestSupport.ticker("66831000"));

        JsonNode message = read(json);
        assertThat(message.path("type").asText()).isEqualTo("ticker");
        assertThat(message.path("symbol").asText()).isEqualTo("BTC");
        assertThat(message.path("price").asLong()).isEqualTo(66831000L);
        assertThat(message.path("changeRate").asDouble()).isEqualTo(0.001243483);
        assertThat(message.path("changePrice").asLong()).isEqualTo(83000L);
        assertThat(message.path("open").asLong()).isEqualTo(66716000L);
        assertThat(message.path("high").asLong()).isEqualTo(67069000L);
        assertThat(message.path("low").asLong()).isEqualTo(66372000L);
        assertThat(message.path("prevClose").asLong()).isEqualTo(66748000L);
        assertThat(message.path("tradeVolume24h").asDouble()).isEqualTo(1344.48355016);
        assertThat(message.path("tradeValue24h").asDouble()).isEqualTo(89933590483.29787);
        assertThat(message.path("timestamp").asLong()).isEqualTo(StreamTestSupport.AT.toEpochMilli());
        assertThat(message.path("price").isNumber()).isTrue();
    }

    @Test
    void 없는_값은_메시지에서_뺀다() throws Exception {
        MarketTicker ticker = new MarketTicker(Market.BTC, new BigDecimal("100"), null, null, null, null, null, null, null, null, null);

        JsonNode message = read(MarketStreamMessages.ticker(ticker));

        assertThat(message.has("price")).isTrue();
        assertThat(message.has("changeRate")).isFalse();
        assertThat(message.has("timestamp")).isFalse();
    }

    @Test
    void 체결_메시지() throws Exception {
        JsonNode message = read(MarketStreamMessages.trade(StreamTestSupport.trade("66831000", "0.00128997")));

        assertThat(message.path("type").asText()).isEqualTo("trade");
        assertThat(message.path("symbol").asText()).isEqualTo("BTC");
        assertThat(message.path("price").asLong()).isEqualTo(66831000L);
        assertThat(message.path("volume").asDouble()).isEqualTo(0.00128997);
        assertThat(message.path("side").asText()).isEqualTo("BUY");
        assertThat(message.path("timestamp").asLong()).isEqualTo(StreamTestSupport.AT.toEpochMilli());
    }

    @Test
    void 수는_지수_표기_없이_쓴다() {
        MarketTrade trade = new MarketTrade(Market.BTC, new BigDecimal("6.6842E+7"), new BigDecimal("0.00000001"), null,
                StreamTestSupport.AT);

        String json = MarketStreamMessages.trade(trade);

        assertThat(json).contains("\"price\":66842000,").contains("\"volume\":0.00000001").doesNotContain("E");
    }

    @Test
    void 호가_메시지는_현재가에_가까운_단계부터다() throws Exception {
        OrderBookSnapshot orderBook = new OrderBookSnapshot(Market.BTC,
                List.of(new OrderBookSnapshot.Level(new BigDecimal("66875000"), new BigDecimal("0.15018503")),
                        new OrderBookSnapshot.Level(new BigDecimal("66876000"), new BigDecimal("0.2"))),
                List.of(new OrderBookSnapshot.Level(new BigDecimal("66831000"), new BigDecimal("0.02990609")),
                        new OrderBookSnapshot.Level(new BigDecimal("66830000"), new BigDecimal("0.0970222"))),
                new BigDecimal("4.80227971"), new BigDecimal("4.82012659"), StreamTestSupport.AT);

        JsonNode message = read(MarketStreamMessages.orderBook(orderBook));

        assertThat(message.path("type").asText()).isEqualTo("orderbook");
        assertThat(message.path("symbol").asText()).isEqualTo("BTC");
        assertThat(message.path("asks")).hasSize(2);
        assertThat(message.path("asks").get(0).path("price").asLong()).isEqualTo(66875000L);
        assertThat(message.path("asks").get(0).path("size").asDouble()).isEqualTo(0.15018503);
        assertThat(message.path("asks").get(1).path("price").asLong()).isEqualTo(66876000L);
        assertThat(message.path("bids").get(0).path("price").asLong()).isEqualTo(66831000L);
        assertThat(message.path("bids").get(1).path("size").asDouble()).isEqualTo(0.0970222);
        assertThat(message.path("totalAskSize").asDouble()).isEqualTo(4.80227971);
        assertThat(message.path("totalBidSize").asDouble()).isEqualTo(4.82012659);
        assertThat(message.path("timestamp").asLong()).isEqualTo(StreamTestSupport.AT.toEpochMilli());
    }

    @Test
    void 구독_확인_메시지의_채널은_정해진_순서로_쓴다() throws Exception {
        JsonNode subscribed = read(MarketStreamMessages.subscribed(Market.BTC,
                List.of(StreamChannel.ORDER_BOOK, StreamChannel.TICKER)));
        JsonNode unsubscribed = read(MarketStreamMessages.unsubscribed(Market.BTC, EnumSet.allOf(StreamChannel.class)));

        assertThat(subscribed.path("type").asText()).isEqualTo("subscribed");
        assertThat(subscribed.path("symbol").asText()).isEqualTo("BTC");
        assertThat(subscribed.path("channels")).extracting(JsonNode::asText).containsExactly("ticker", "orderbook");
        assertThat(unsubscribed.path("type").asText()).isEqualTo("unsubscribed");
        assertThat(unsubscribed.path("channels")).extracting(JsonNode::asText).containsExactly("ticker", "trade", "orderbook");
    }

    @Test
    void 오류와_응답_메시지() throws Exception {
        JsonNode error = read(MarketStreamMessages.error(MockbitErrorCode.UNSUPPORTED_MARKET));

        assertThat(error.path("type").asText()).isEqualTo("error");
        assertThat(error.path("errorCode").asText()).isEqualTo("UNSUPPORTED_MARKET");
        assertThat(error.path("message").asText()).isEqualTo("지원하지 않는 종목입니다.");
        assertThat(read(MarketStreamMessages.pong()).path("type").asText()).isEqualTo("pong");
    }

    @Test
    void 화면이_보내는_채널_이름으로_채널을_찾는다() {
        assertThat(StreamChannel.find("ticker")).contains(StreamChannel.TICKER);
        assertThat(StreamChannel.find("trade")).contains(StreamChannel.TRADE);
        assertThat(StreamChannel.find(" OrderBook ")).contains(StreamChannel.ORDER_BOOK);
        assertThat(StreamChannel.find("candle")).isEmpty();
        assertThat(StreamChannel.find(null)).isEmpty();
    }
}
