package com.example.mockbit.market.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * 한 시점의 호가. asks(매도)와 bids(매수) 모두 현재가에 가까운 단계부터 담고, MAX_DEPTH 단계까지만 가진다.
 *
 * @param totalAskSize 매도 호가 잔량의 합. 시세 공급처가 주지 않으면 null이다.
 * @param totalBidSize 매수 호가 잔량의 합. 시세 공급처가 주지 않으면 null이다.
 * @param at           시세 공급처가 이 호가를 만든 시각
 */
public record OrderBookSnapshot(
        Market market,
        List<Level> asks,
        List<Level> bids,
        BigDecimal totalAskSize,
        BigDecimal totalBidSize,
        Instant at
) {

    /** 화면에 보내는 호가 단계 수. 이보다 먼 단계는 버린다. */
    public static final int MAX_DEPTH = 15;

    public OrderBookSnapshot {
        asks = nearest(asks);
        bids = nearest(bids);
    }

    private static List<Level> nearest(List<Level> levels) {
        return List.copyOf(levels.size() > MAX_DEPTH ? levels.subList(0, MAX_DEPTH) : levels);
    }

    /**
     * 호가 한 단계.
     *
     * @param size 이 가격에 쌓인 잔량
     */
    public record Level(BigDecimal price, BigDecimal size) {
    }
}
