package com.example.mockbit.market.domain;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * 거래소에서 일어난 체결 한 건.
 *
 * @param side 체결을 일으킨 쪽. 시세 공급처가 주지 않으면 null이다.
 * @param at   체결된 시각
 */
public record MarketTrade(
        Market market,
        BigDecimal price,
        BigDecimal volume,
        TradeSide side,
        Instant at
) {
}
