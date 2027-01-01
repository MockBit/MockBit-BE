package com.example.mockbit.market.application;

import com.example.mockbit.market.domain.MarketTicker;
import com.example.mockbit.market.domain.MarketTrade;
import com.example.mockbit.market.domain.OrderBookSnapshot;

/**
 * 실시간 시세를 넘겨받는 쪽. 필요한 것만 구현한다.
 * <p>
 * 시세 공급처의 수신 스레드에서 불리므로 오래 걸리는 일은 여기서 하지 않는다.
 * 늦어지면 현재가가 늦게 들어와 청산과 체결이 함께 늦어진다.
 */
public interface MarketDataListener {

    default void onTicker(MarketTicker ticker) {
    }

    /** 실시간으로 일어난 체결만 온다. 같은 체결이 두 번 오지 않는다. */
    default void onTrade(MarketTrade trade) {
    }

    default void onOrderBook(OrderBookSnapshot orderBook) {
    }
}
