package com.example.mockbit.market.domain;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * 한 종목의 현재가와 오늘의 흐름. price와 at 말고는 시세 공급처가 주지 않으면 null일 수 있다.
 *
 * @param price          마지막 체결가(현재가)
 * @param changeRate     전일 종가 대비 등락률. 0.01이 1%이고 내렸으면 음수다.
 * @param changePrice    전일 종가 대비 등락액. 내렸으면 음수다.
 * @param tradeVolume24h 최근 24시간 거래량
 * @param tradeValue24h  최근 24시간 거래대금
 * @param at             시세 공급처가 이 값을 만든 시각
 */
public record MarketTicker(
        Market market,
        BigDecimal price,
        BigDecimal changeRate,
        BigDecimal changePrice,
        BigDecimal open,
        BigDecimal high,
        BigDecimal low,
        BigDecimal prevClose,
        BigDecimal tradeVolume24h,
        BigDecimal tradeValue24h,
        Instant at
) {
}
