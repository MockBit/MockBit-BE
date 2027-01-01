package com.example.mockbit.market.application;

import com.example.mockbit.market.domain.MarketTicker;
import com.example.mockbit.market.domain.MarketTrade;
import com.example.mockbit.market.domain.OrderBookSnapshot;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.function.Consumer;

/**
 * 시세 공급처가 받은 실시간 시세를 듣는 쪽 모두에게 넘긴다.
 * <p>
 * 시세를 어디서 받아 오든(지금은 업비트) 받은 값을 여기에 넘기면 된다. 그래서 공급처를 바꿔도 듣는 쪽은 그대로다.
 * 한 곳이 실패해도 나머지에는 그대로 넘긴다.
 */
@Slf4j
@Component
public class MarketDataPublisher {

    private final List<MarketDataListener> listeners;

    public MarketDataPublisher(List<MarketDataListener> listeners) {
        this.listeners = List.copyOf(listeners);
    }

    public void publish(MarketTicker ticker) {
        forEachListener(listener -> listener.onTicker(ticker));
    }

    public void publish(MarketTrade trade) {
        forEachListener(listener -> listener.onTrade(trade));
    }

    public void publish(OrderBookSnapshot orderBook) {
        forEachListener(listener -> listener.onOrderBook(orderBook));
    }

    private void forEachListener(Consumer<MarketDataListener> action) {
        for (MarketDataListener listener : listeners) {
            try {
                action.accept(listener);
            } catch (RuntimeException e) {
                log.error("시세를 넘기지 못했습니다. - Listener: {}, Error: {}",
                        listener.getClass().getSimpleName(), e.getMessage(), e);
            }
        }
    }
}
