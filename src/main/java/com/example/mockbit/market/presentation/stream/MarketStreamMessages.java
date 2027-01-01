package com.example.mockbit.market.presentation.stream;

import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.market.domain.Market;
import com.example.mockbit.market.domain.MarketTicker;
import com.example.mockbit.market.domain.MarketTrade;
import com.example.mockbit.market.domain.OrderBookSnapshot;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.StreamWriteFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.List;

/**
 * 시세 웹소켓으로 화면에 보내는 메시지를 만든다. 모든 메시지는 type으로 구분하고, 수는 지수 표기 없이 쓴다.
 */
final class MarketStreamMessages {

    private static final ObjectMapper MAPPER = JsonMapper.builder()
            .enable(StreamWriteFeature.WRITE_BIGDECIMAL_AS_PLAIN)
            .serializationInclusion(JsonInclude.Include.NON_NULL)
            .build();

    private MarketStreamMessages() {
    }

    static String ticker(MarketTicker ticker) {
        return write(new Ticker("ticker", ticker.market().symbol(), ticker.price(), ticker.changeRate(), ticker.changePrice(),
                ticker.open(), ticker.high(), ticker.low(), ticker.prevClose(),
                ticker.tradeVolume24h(), ticker.tradeValue24h(), millis(ticker.at())));
    }

    static String trade(MarketTrade trade) {
        return write(new Trade("trade", trade.market().symbol(), trade.price(), trade.volume(),
                trade.side() == null ? null : trade.side().name(), millis(trade.at())));
    }

    static String orderBook(OrderBookSnapshot orderBook) {
        return write(new OrderBook("orderbook", orderBook.market().symbol(),
                levels(orderBook.asks()), levels(orderBook.bids()),
                orderBook.totalAskSize(), orderBook.totalBidSize(), millis(orderBook.at())));
    }

    static String subscribed(Market market, Collection<StreamChannel> channels) {
        return write(new Subscription("subscribed", market.symbol(), keys(channels)));
    }

    static String unsubscribed(Market market, Collection<StreamChannel> channels) {
        return write(new Subscription("unsubscribed", market.symbol(), keys(channels)));
    }

    static String pong() {
        return "{\"type\":\"pong\"}";
    }

    static String error(MockbitErrorCode errorCode) {
        return write(new Error("error", errorCode.name(), errorCode.getMessage()));
    }

    private static List<Level> levels(List<OrderBookSnapshot.Level> levels) {
        return levels.stream().map(level -> new Level(level.price(), level.size())).toList();
    }

    private static List<String> keys(Collection<StreamChannel> channels) {
        return channels.stream().sorted().map(StreamChannel::key).toList();
    }

    private static Long millis(Instant time) {
        return time == null ? null : time.toEpochMilli();
    }

    private static String write(Object message) {
        try {
            return MAPPER.writeValueAsString(message);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("시세 메시지를 만들지 못했습니다.", e);
        }
    }

    private record Ticker(String type, String symbol, BigDecimal price, BigDecimal changeRate, BigDecimal changePrice,
                          BigDecimal open, BigDecimal high, BigDecimal low, BigDecimal prevClose,
                          BigDecimal tradeVolume24h, BigDecimal tradeValue24h, Long timestamp) {
    }

    private record Trade(String type, String symbol, BigDecimal price, BigDecimal volume, String side, Long timestamp) {
    }

    private record OrderBook(String type, String symbol, List<Level> asks, List<Level> bids,
                             BigDecimal totalAskSize, BigDecimal totalBidSize, Long timestamp) {
    }

    private record Level(BigDecimal price, BigDecimal size) {
    }

    private record Subscription(String type, String symbol, List<String> channels) {
    }

    private record Error(String type, String errorCode, String message) {
    }
}
