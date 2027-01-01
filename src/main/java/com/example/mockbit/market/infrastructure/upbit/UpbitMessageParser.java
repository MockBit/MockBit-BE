package com.example.mockbit.market.infrastructure.upbit;

import com.example.mockbit.market.application.MarketDataPublisher;
import com.example.mockbit.market.domain.Market;
import com.example.mockbit.market.domain.MarketTicker;
import com.example.mockbit.market.domain.MarketTrade;
import com.example.mockbit.market.domain.OrderBookSnapshot;
import com.example.mockbit.market.domain.TradeSide;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 업비트 웹소켓 메시지(현재가 ticker, 체결 trade, 호가 orderbook)를 읽어 시세로 바꾼 뒤 넘긴다.
 * 거래하지 않는 종목이거나 꼭 있어야 할 값이 없는 메시지는 버린다.
 * <p>
 * 구독 요청을 보낼 때마다 업비트는 종류마다 스냅샷을 한 번씩 보내는데, 이 스냅샷은 방금 받은 실시간 값보다 옛 것일 때가 있다
 * (실제로 수백 ms에서 몇 초 전의 값이 왔다). 그대로 넘기면 현재가와 호가가 잠깐 옛 값으로 되돌아간다.
 * 그래서 현재가·호가의 스냅샷이 이미 넘긴 값보다 옛 것이면 스냅샷 대신 이미 넘긴 값을 한 번 더 넘긴다.
 * 다시 넘기는 까닭은 값은 그대로여도 '방금 확인한 값'이라는 것은 알려야 하기 때문이다(현재가가 오래됐다고 주문이 막히지 않게).
 */
final class UpbitMessageParser {

    static final String TICKER = "ticker";
    static final String TRADE = "trade";
    static final String ORDER_BOOK = "orderbook";

    private static final String SNAPSHOT = "SNAPSHOT";

    /** 소수를 double로 읽으면 값이 미세하게 달라질 수 있어 받은 글자 그대로 BigDecimal로 읽는다. */
    private final ObjectMapper objectMapper = JsonMapper.builder()
            .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
            .build();
    /** 종목마다 마지막으로 넘긴 현재가와 호가 */
    private final Map<Market, MarketTicker> latestTickers = new ConcurrentHashMap<>();
    private final Map<Market, OrderBookSnapshot> latestOrderBooks = new ConcurrentHashMap<>();

    void read(String json, MarketDataPublisher publisher) throws JsonProcessingException {
        JsonNode message = objectMapper.readTree(json);
        Optional<Market> market = UpbitMarketCode.find(message.path("code").asText(null));
        if (market.isEmpty()) {
            return;
        }
        switch (message.path("type").asText("")) {
            case TICKER -> readTicker(market.get(), message, publisher);
            case TRADE -> readTrade(market.get(), message, publisher);
            case ORDER_BOOK -> readOrderBook(market.get(), message, publisher);
            default -> {
                // 모르는 종류의 메시지
            }
        }
    }

    private void readTicker(Market market, JsonNode message, MarketDataPublisher publisher) {
        BigDecimal price = decimal(message, "trade_price");
        if (price == null) {
            return;
        }
        MarketTicker ticker = new MarketTicker(
                market,
                price,
                decimal(message, "signed_change_rate"),
                decimal(message, "signed_change_price"),
                decimal(message, "opening_price"),
                decimal(message, "high_price"),
                decimal(message, "low_price"),
                decimal(message, "prev_closing_price"),
                decimal(message, "acc_trade_volume_24h"),
                decimal(message, "acc_trade_price_24h"),
                time(message, "timestamp")
        );
        MarketTicker latest = latestTickers.get(market);
        if (latest != null && isSnapshot(message) && isOlder(ticker.at(), latest.at())) {
            publisher.publish(latest);
            return;
        }
        latestTickers.put(market, ticker);
        publisher.publish(ticker);
    }

    /**
     * 구독 요청을 보낼 때마다 업비트는 마지막 체결을 스냅샷으로 한 번 더 보낸다. 이미 넘긴 체결이므로 버린다.
     * 그러지 않으면 차트의 거래량이 두 번 더해진다.
     */
    private void readTrade(Market market, JsonNode message, MarketDataPublisher publisher) {
        if (isSnapshot(message)) {
            return;
        }
        BigDecimal price = decimal(message, "trade_price");
        BigDecimal volume = decimal(message, "trade_volume");
        Instant tradedAt = time(message, "trade_timestamp");
        if (price == null || volume == null || tradedAt == null) {
            return;
        }
        publisher.publish(new MarketTrade(market, price, volume, side(message.path("ask_bid").asText(null)), tradedAt));
    }

    private void readOrderBook(Market market, JsonNode message, MarketDataPublisher publisher) {
        List<OrderBookSnapshot.Level> asks = new ArrayList<>();
        List<OrderBookSnapshot.Level> bids = new ArrayList<>();
        for (JsonNode unit : message.path("orderbook_units")) {
            if (asks.size() >= OrderBookSnapshot.MAX_DEPTH) {
                break;
            }
            BigDecimal askPrice = decimal(unit, "ask_price");
            BigDecimal askSize = decimal(unit, "ask_size");
            BigDecimal bidPrice = decimal(unit, "bid_price");
            BigDecimal bidSize = decimal(unit, "bid_size");
            if (askPrice == null || askSize == null || bidPrice == null || bidSize == null) {
                continue;
            }
            asks.add(new OrderBookSnapshot.Level(askPrice, askSize));
            bids.add(new OrderBookSnapshot.Level(bidPrice, bidSize));
        }
        if (asks.isEmpty()) {
            return;
        }
        OrderBookSnapshot orderBook = new OrderBookSnapshot(
                market,
                asks,
                bids,
                decimal(message, "total_ask_size"),
                decimal(message, "total_bid_size"),
                time(message, "timestamp")
        );
        OrderBookSnapshot latest = latestOrderBooks.get(market);
        if (latest != null && isSnapshot(message) && isOlder(orderBook.at(), latest.at())) {
            publisher.publish(latest);
            return;
        }
        latestOrderBooks.put(market, orderBook);
        publisher.publish(orderBook);
    }

    private boolean isSnapshot(JsonNode message) {
        return SNAPSHOT.equals(message.path("stream_type").asText(null));
    }

    /** 실시간 값은 시각이 어떻든 늘 받아들인다. 그래서 시각이 잘못 찍힌 값이 한 번 와도 다음 실시간 값에서 바로잡힌다. */
    private boolean isOlder(Instant snapshotAt, Instant latestAt) {
        return snapshotAt != null && latestAt != null && snapshotAt.isBefore(latestAt);
    }

    /** 업비트의 BID는 매수 주문이 매도 호가를 받아 체결된 것이다. */
    private TradeSide side(String askBid) {
        if ("BID".equals(askBid)) {
            return TradeSide.BUY;
        }
        if ("ASK".equals(askBid)) {
            return TradeSide.SELL;
        }
        return null;
    }

    /** 1.45123E8이나 66842000.0처럼 온 값도 같은 수로 읽고, 뒤에 붙은 0은 떼어 낸다. */
    private BigDecimal decimal(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || !value.isNumber()) {
            return null;
        }
        return value.decimalValue().stripTrailingZeros();
    }

    private Instant time(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || !value.canConvertToLong() || value.asLong() <= 0) {
            return null;
        }
        return Instant.ofEpochMilli(value.asLong());
    }
}
