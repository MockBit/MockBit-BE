package com.example.mockbit.market.domain;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * 캔들 하나.
 *
 * @param startedAt 이 캔들이 시작한 시각
 * @param volume    이 캔들 동안 거래된 수량
 */
public record Candle(
        Instant startedAt,
        BigDecimal open,
        BigDecimal high,
        BigDecimal low,
        BigDecimal close,
        BigDecimal volume
) {
}
