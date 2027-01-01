package com.example.mockbit.market;

import com.example.mockbit.market.application.MarketDataListener;
import com.example.mockbit.market.application.MarketDataPublisher;
import com.example.mockbit.market.domain.Market;
import com.example.mockbit.market.domain.MarketTicker;
import com.example.mockbit.market.domain.MarketTrade;
import com.example.mockbit.market.domain.OrderBookSnapshot;
import com.example.mockbit.market.domain.TradeSide;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

class MarketDataPublisherTest {

    private static final Instant AT = Instant.parse("2027-01-01T13:27:52Z");

    private final RecordingMarketDataListener first = new RecordingMarketDataListener();
    private final RecordingMarketDataListener second = new RecordingMarketDataListener();

    private final MarketTicker ticker = new MarketTicker(Market.BTC, new BigDecimal("66831000"),
            null, null, null, null, null, null, null, null, AT);
    private final MarketTrade trade = new MarketTrade(Market.BTC, new BigDecimal("66831000"), new BigDecimal("0.1"), TradeSide.SELL, AT);
    private final OrderBookSnapshot orderBook = new OrderBookSnapshot(Market.BTC,
            List.of(new OrderBookSnapshot.Level(new BigDecimal("66875000"), new BigDecimal("0.15"))),
            List.of(new OrderBookSnapshot.Level(new BigDecimal("66831000"), new BigDecimal("0.02"))),
            null, null, AT);

    @Test
    void 받은_시세를_듣는_쪽_모두에게_넘긴다() {
        MarketDataPublisher publisher = new MarketDataPublisher(List.of(first, second));

        publisher.publish(ticker);
        publisher.publish(trade);
        publisher.publish(orderBook);

        for (RecordingMarketDataListener listener : List.of(first, second)) {
            assertThat(listener.tickers).containsExactly(ticker);
            assertThat(listener.trades).containsExactly(trade);
            assertThat(listener.orderBooks).containsExactly(orderBook);
        }
    }

    @Test
    void 한_곳이_실패해도_나머지에는_넘긴다() {
        MarketDataListener broken = new MarketDataListener() {
            @Override
            public void onTicker(MarketTicker ticker) {
                throw new IllegalStateException("고장");
            }

            @Override
            public void onTrade(MarketTrade trade) {
                throw new IllegalStateException("고장");
            }

            @Override
            public void onOrderBook(OrderBookSnapshot orderBook) {
                throw new IllegalStateException("고장");
            }
        };
        MarketDataPublisher publisher = new MarketDataPublisher(List.of(broken, first));

        assertThatCode(() -> {
            publisher.publish(ticker);
            publisher.publish(trade);
            publisher.publish(orderBook);
        }).doesNotThrowAnyException();

        assertThat(first.tickers).hasSize(1);
        assertThat(first.trades).hasSize(1);
        assertThat(first.orderBooks).hasSize(1);
    }

    @Test
    void 듣는_쪽이_필요_없는_시세는_구현하지_않아도_된다() {
        MarketDataPublisher publisher = new MarketDataPublisher(List.of(new MarketDataListener() {
        }));

        assertThatCode(() -> {
            publisher.publish(ticker);
            publisher.publish(trade);
            publisher.publish(orderBook);
        }).doesNotThrowAnyException();
    }

    @Test
    void 호가는_정해진_단계까지만_가진다() {
        List<OrderBookSnapshot.Level> levels = java.util.stream.IntStream.range(0, 30)
                .mapToObj(i -> new OrderBookSnapshot.Level(new BigDecimal(66875000 + i), BigDecimal.ONE))
                .toList();

        OrderBookSnapshot snapshot = new OrderBookSnapshot(Market.BTC, levels, levels.subList(0, 3), null, null, AT);

        assertThat(snapshot.asks()).hasSize(OrderBookSnapshot.MAX_DEPTH);
        assertThat(snapshot.asks().get(0).price()).isEqualByComparingTo("66875000");
        assertThat(snapshot.bids()).hasSize(3);
    }
}
