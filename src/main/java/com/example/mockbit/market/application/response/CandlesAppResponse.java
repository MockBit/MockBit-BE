package com.example.mockbit.market.application.response;

import com.example.mockbit.common.json.PlainDecimalSerializer;
import com.example.mockbit.market.domain.Candle;
import com.example.mockbit.market.domain.CandleUnit;
import com.example.mockbit.market.domain.Market;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;

import java.math.BigDecimal;
import java.util.List;

/**
 * 캔들 조회 결과.
 *
 * @param unit    캔들 단위. 분봉과 일봉은 분 단위 숫자(일봉은 1440), 주봉은 week, 월봉은 month다.
 * @param hasMore 더 이전 캔들이 있을 수 있으면 true
 * @param candles 오래된 것부터 늘어놓은 캔들
 */
public record CandlesAppResponse(
        String symbol,
        String unit,
        boolean hasMore,
        List<Item> candles
) {

    public static CandlesAppResponse of(Market market, CandleUnit unit, List<Candle> candles, boolean hasMore) {
        return new CandlesAppResponse(market.symbol(), unit.key(), hasMore, candles.stream().map(Item::from).toList());
    }

    /**
     * @param timestamp 캔들이 시작한 시각(ms)
     */
    public record Item(
            long timestamp,
            @JsonSerialize(using = PlainDecimalSerializer.class) BigDecimal open,
            @JsonSerialize(using = PlainDecimalSerializer.class) BigDecimal high,
            @JsonSerialize(using = PlainDecimalSerializer.class) BigDecimal low,
            @JsonSerialize(using = PlainDecimalSerializer.class) BigDecimal close,
            @JsonSerialize(using = PlainDecimalSerializer.class) BigDecimal volume
    ) {

        static Item from(Candle candle) {
            return new Item(candle.startedAt().toEpochMilli(),
                    candle.open(), candle.high(), candle.low(), candle.close(), candle.volume());
        }
    }
}
