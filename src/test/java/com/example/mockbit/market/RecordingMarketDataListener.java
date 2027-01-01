package com.example.mockbit.market;

import com.example.mockbit.market.application.MarketDataListener;
import com.example.mockbit.market.domain.MarketTicker;
import com.example.mockbit.market.domain.MarketTrade;
import com.example.mockbit.market.domain.OrderBookSnapshot;

import java.util.ArrayList;
import java.util.List;

/**
 * 넘겨받은 시세를 모아 두는 테스트용 수신자.
 */
public class RecordingMarketDataListener implements MarketDataListener {

    public final List<MarketTicker> tickers = new ArrayList<>();
    public final List<MarketTrade> trades = new ArrayList<>();
    public final List<OrderBookSnapshot> orderBooks = new ArrayList<>();

    @Override
    public void onTicker(MarketTicker ticker) {
        tickers.add(ticker);
    }

    @Override
    public void onTrade(MarketTrade trade) {
        trades.add(trade);
    }

    @Override
    public void onOrderBook(OrderBookSnapshot orderBook) {
        orderBooks.add(orderBook);
    }

    public boolean isEmpty() {
        return tickers.isEmpty() && trades.isEmpty() && orderBooks.isEmpty();
    }
}
