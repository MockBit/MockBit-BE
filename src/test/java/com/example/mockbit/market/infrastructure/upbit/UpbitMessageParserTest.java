package com.example.mockbit.market.infrastructure.upbit;

import com.example.mockbit.market.RecordingMarketDataListener;
import com.example.mockbit.market.application.MarketDataPublisher;
import com.example.mockbit.market.domain.Market;
import com.example.mockbit.market.domain.MarketTicker;
import com.example.mockbit.market.domain.MarketTrade;
import com.example.mockbit.market.domain.OrderBookSnapshot;
import com.example.mockbit.market.domain.TradeSide;
import com.fasterxml.jackson.core.JsonProcessingException;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 업비트가 실제로 보내는 메시지 모양(2027-01-01에 받아 본 것)으로 확인한다.
 */
class UpbitMessageParserTest {

    private static final String TICKER = """
            {"type":"ticker","code":"KRW-BTC","opening_price":66716000,"high_price":67069000,"low_price":66372000,
             "trade_price":66831000,"prev_closing_price":66748000,"acc_trade_price":32556206240.36397,"change":"RISE",
             "change_price":83000,"signed_change_price":83000,"change_rate":0.001243483,"signed_change_rate":0.001243483,
             "ask_bid":"BID","trade_volume":0.00128997,"acc_trade_volume":487.92353583,"trade_timestamp":1798810072864,
             "timestamp":1798810075345,"acc_trade_price_24h":89933590483.29787,"acc_trade_volume_24h":1344.48355016,
             "stream_type":"SNAPSHOT"}""";

    private static final String TRADE = """
            {"type":"trade","code":"KRW-BTC","timestamp":1798810072906,"trade_timestamp":1798810072864,
             "trade_price":66831000,"trade_volume":0.00128997,"ask_bid":"%s","prev_closing_price":66748000,
             "sequential_id":17988100728640000,"stream_type":"%s"}""";

    private final RecordingMarketDataListener received = new RecordingMarketDataListener();
    private final MarketDataPublisher publisher = new MarketDataPublisher(List.of(received));
    private final UpbitMessageParser parser = new UpbitMessageParser();

    private void read(String json) throws JsonProcessingException {
        parser.read(json, publisher);
    }

    private String orderBook(int units) {
        String levels = IntStream.range(0, units)
                .mapToObj(i -> "{\"ask_price\":%d,\"bid_price\":%d,\"ask_size\":0.1%d,\"bid_size\":0.2%d}"
                        .formatted(66875000 + i * 1000, 66831000 - i * 1000, i, i))
                .collect(Collectors.joining(","));
        return "{\"type\":\"orderbook\",\"code\":\"KRW-BTC\",\"timestamp\":1798810077002,\"total_ask_size\":4.80227971,"
                + "\"total_bid_size\":4.82012659,\"orderbook_units\":[" + levels + "],\"stream_type\":\"REALTIME\",\"level\":0}";
    }

    @Test
    void 현재가_메시지를_읽는다() throws Exception {
        read(TICKER);

        assertThat(received.tickers).hasSize(1);
        MarketTicker ticker = received.tickers.get(0);
        assertThat(ticker.market()).isEqualTo(Market.BTC);
        assertThat(ticker.price()).isEqualByComparingTo("66831000");
        assertThat(ticker.changeRate()).isEqualByComparingTo("0.001243483");
        assertThat(ticker.changePrice()).isEqualByComparingTo("83000");
        assertThat(ticker.open()).isEqualByComparingTo("66716000");
        assertThat(ticker.high()).isEqualByComparingTo("67069000");
        assertThat(ticker.low()).isEqualByComparingTo("66372000");
        assertThat(ticker.prevClose()).isEqualByComparingTo("66748000");
        assertThat(ticker.tradeVolume24h()).isEqualByComparingTo("1344.48355016");
        assertThat(ticker.tradeValue24h()).isEqualByComparingTo("89933590483.29787");
        assertThat(ticker.at()).isEqualTo(Instant.ofEpochMilli(1798810075345L));
    }

    @Test
    void 내린_종목의_등락은_음수다() throws Exception {
        read("{\"type\":\"ticker\",\"code\":\"KRW-BTC\",\"trade_price\":64853000,"
                + "\"signed_change_price\":-1214000,\"signed_change_rate\":-0.0183752857}");

        assertThat(received.tickers.get(0).changePrice()).isEqualByComparingTo("-1214000");
        assertThat(received.tickers.get(0).changeRate()).isEqualByComparingTo("-0.0183752857");
    }

    @Test
    void 지수_표기나_소수점이_붙은_값도_같은_수로_읽는다() throws Exception {
        read("{\"type\":\"ticker\",\"code\":\"KRW-BTC\",\"trade_price\":1.45123E8,\"high_price\":66842000.0}");

        assertThat(received.tickers.get(0).price().toPlainString()).isEqualTo("145123000");
        assertThat(received.tickers.get(0).high().toPlainString()).isEqualTo("66842000");
    }

    @Test
    void 가격만_있는_현재가도_읽고_없는_값은_비워_둔다() throws Exception {
        read("{\"type\":\"ticker\",\"code\":\"KRW-BTC\",\"trade_price\":100}");

        MarketTicker ticker = received.tickers.get(0);
        assertThat(ticker.price()).isEqualByComparingTo("100");
        assertThat(ticker.changeRate()).isNull();
        assertThat(ticker.tradeValue24h()).isNull();
        assertThat(ticker.at()).isNull();
    }

    @Test
    void 실시간_체결을_읽는다() throws Exception {
        read(TRADE.formatted("BID", "REALTIME"));

        assertThat(received.trades).hasSize(1);
        MarketTrade trade = received.trades.get(0);
        assertThat(trade.market()).isEqualTo(Market.BTC);
        assertThat(trade.price()).isEqualByComparingTo("66831000");
        assertThat(trade.volume()).isEqualByComparingTo("0.00128997");
        assertThat(trade.side()).isEqualTo(TradeSide.BUY);
        assertThat(trade.at()).isEqualTo(Instant.ofEpochMilli(1798810072864L));
    }

    @Test
    void 매도_체결은_SELL이다() throws Exception {
        read(TRADE.formatted("ASK", "REALTIME"));

        assertThat(received.trades.get(0).side()).isEqualTo(TradeSide.SELL);
    }

    @Test
    void 구독할_때마다_다시_오는_체결_스냅샷은_버린다() throws Exception {
        // 서버는 10초마다 구독을 다시 보내고, 그때마다 마지막 체결이 스냅샷으로 한 번 더 온다.
        read(TRADE.formatted("BID", "REALTIME"));
        read(TRADE.formatted("BID", "SNAPSHOT"));
        read(TRADE.formatted("BID", "SNAPSHOT"));

        assertThat(received.trades).hasSize(1);
    }

    @Test
    void 번호가_같은_실시간_체결은_서로_다른_체결이므로_모두_넘긴다() throws Exception {
        // 업비트는 같은 순간에 나뉘어 체결된 건들을 같은 sequential_id로 보낸다. 번호로 걸러 내면 거래량이 빠진다.
        read(TRADE.formatted("BID", "REALTIME"));
        read(TRADE.formatted("BID", "REALTIME"));

        assertThat(received.trades).hasSize(2);
    }

    @Test
    void 값이_빠진_체결은_버린다() throws Exception {
        read("{\"type\":\"trade\",\"code\":\"KRW-BTC\",\"trade_price\":66831000,\"trade_timestamp\":1798810072864}");
        read("{\"type\":\"trade\",\"code\":\"KRW-BTC\",\"trade_price\":66831000,\"trade_volume\":0.1}");

        assertThat(received.trades).isEmpty();
    }

    @Test
    void 호가를_현재가에_가까운_단계부터_읽는다() throws Exception {
        read(orderBook(3));

        assertThat(received.orderBooks).hasSize(1);
        OrderBookSnapshot orderBook = received.orderBooks.get(0);
        assertThat(orderBook.market()).isEqualTo(Market.BTC);
        assertThat(orderBook.asks()).extracting(level -> level.price().toPlainString())
                .containsExactly("66875000", "66876000", "66877000");
        assertThat(orderBook.bids()).extracting(level -> level.price().toPlainString())
                .containsExactly("66831000", "66830000", "66829000");
        assertThat(orderBook.asks().get(1).size()).isEqualByComparingTo("0.11");
        assertThat(orderBook.bids().get(2).size()).isEqualByComparingTo("0.22");
        assertThat(orderBook.totalAskSize()).isEqualByComparingTo("4.80227971");
        assertThat(orderBook.totalBidSize()).isEqualByComparingTo("4.82012659");
        assertThat(orderBook.at()).isEqualTo(Instant.ofEpochMilli(1798810077002L));
    }

    @Test
    void 호가는_정해진_단계까지만_담는다() throws Exception {
        read(orderBook(30));

        OrderBookSnapshot orderBook = received.orderBooks.get(0);
        assertThat(orderBook.asks()).hasSize(OrderBookSnapshot.MAX_DEPTH);
        assertThat(orderBook.bids()).hasSize(OrderBookSnapshot.MAX_DEPTH);
        assertThat(orderBook.asks().get(0).price()).isEqualByComparingTo("66875000");
    }

    @Test
    void 단계가_없는_호가는_버린다() throws Exception {
        read("{\"type\":\"orderbook\",\"code\":\"KRW-BTC\",\"timestamp\":1798810077002,\"orderbook_units\":[]}");
        read("{\"type\":\"orderbook\",\"code\":\"KRW-BTC\",\"timestamp\":1798810077002}");

        assertThat(received.orderBooks).isEmpty();
    }

    private String ticker(long price, long timestamp, String streamType) {
        return "{\"type\":\"ticker\",\"code\":\"KRW-BTC\",\"trade_price\":%d,\"timestamp\":%d,\"stream_type\":\"%s\"}"
                .formatted(price, timestamp, streamType);
    }

    private String orderBookAt(long bestAsk, long timestamp, String streamType) {
        return ("{\"type\":\"orderbook\",\"code\":\"KRW-BTC\",\"timestamp\":%d,\"stream_type\":\"%s\",\"orderbook_units\":["
                + "{\"ask_price\":%d,\"bid_price\":%d,\"ask_size\":0.1,\"bid_size\":0.2}]}")
                .formatted(timestamp, streamType, bestAsk, bestAsk - 1000);
    }

    @Test
    void 방금_받은_실시간_현재가보다_옛_스냅샷이_오면_현재가를_되돌리지_않는다() throws Exception {
        // 실제로 있었던 일: 구독을 다시 보내자 290ms 전의 값이 스냅샷으로 왔다.
        read(ticker(66831000, 1798810075345L, "REALTIME"));
        read(ticker(66820000, 1798810075055L, "SNAPSHOT"));

        // 옛 값 대신 이미 넘긴 값을 한 번 더 넘긴다. 값은 같아도 방금 확인했다는 것은 알려야 한다.
        assertThat(received.tickers).hasSize(2);
        assertThat(received.tickers).allSatisfy(ticker -> assertThat(ticker.price()).isEqualByComparingTo("66831000"));
    }

    @Test
    void 이미_받은_값과_같거나_새로운_스냅샷은_그대로_넘긴다() throws Exception {
        read(ticker(66831000, 1798810075345L, "REALTIME"));
        read(ticker(66831000, 1798810075345L, "SNAPSHOT"));
        read(ticker(66840000, 1798810085000L, "SNAPSHOT"));

        assertThat(received.tickers).extracting(ticker -> ticker.price().toPlainString())
                .containsExactly("66831000", "66831000", "66840000");
    }

    @Test
    void 실시간_현재가는_시각이_어떻든_늘_넘긴다() throws Exception {
        // 시각이 한 번 잘못 찍혀 와도 그 뒤의 실시간 값이 막히면 안 된다.
        read(ticker(66831000, 9998810075345L, "REALTIME"));
        read(ticker(66840000, 1798810075345L, "REALTIME"));
        read(ticker(66850000, 1798810075300L, "SNAPSHOT"));

        assertThat(received.tickers).extracting(ticker -> ticker.price().toPlainString())
                .containsExactly("66831000", "66840000", "66840000");
    }

    @Test
    void 옛_현재가_스냅샷을_막을_때_시각이_없는_값은_막지_않는다() throws Exception {
        read(ticker(66831000, 1798810075345L, "REALTIME"));
        read("{\"type\":\"ticker\",\"code\":\"KRW-BTC\",\"trade_price\":66840000,\"stream_type\":\"SNAPSHOT\"}");

        assertThat(received.tickers).last().satisfies(ticker -> assertThat(ticker.price()).isEqualByComparingTo("66840000"));
    }

    @Test
    void 방금_받은_실시간_호가보다_옛_스냅샷이_오면_호가를_되돌리지_않는다() throws Exception {
        read(orderBookAt(66875000, 1798810077002L, "REALTIME"));
        read(orderBookAt(66870000, 1798810076000L, "SNAPSHOT"));
        read(orderBookAt(66880000, 1798810078000L, "SNAPSHOT"));

        assertThat(received.orderBooks).extracting(orderBook -> orderBook.asks().get(0).price().toPlainString())
                .containsExactly("66875000", "66875000", "66880000");
    }

    @Test
    void 거래하지_않는_종목이나_모르는_종류의_메시지는_버린다() throws Exception {
        read("{\"type\":\"ticker\",\"code\":\"KRW-NOPE\",\"trade_price\":100}");
        read("{\"type\":\"candle.1s\",\"code\":\"KRW-BTC\",\"trade_price\":100}");
        read("{\"code\":\"KRW-BTC\",\"trade_price\":100}");
        read("{\"status\":\"UP\"}");

        assertThat(received.isEmpty()).isTrue();
    }

    @Test
    void 체결_메시지를_현재가로_잘못_읽지_않는다() throws Exception {
        // 체결 메시지에도 trade_price가 있다. 종류를 보지 않으면 체결이 현재가로도 한 번 더 넘어간다.
        read(TRADE.formatted("BID", "REALTIME"));

        assertThat(received.tickers).isEmpty();
    }

    @Test
    void JSON이_아닌_메시지는_예외다() {
        assertThatThrownBy(() -> read("not json")).isInstanceOf(JsonProcessingException.class);
    }
}
