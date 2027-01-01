package com.example.mockbit.market.application;

import com.example.mockbit.market.domain.Candle;
import com.example.mockbit.market.domain.CandleUnit;
import com.example.mockbit.market.domain.Market;

import java.time.Instant;
import java.util.List;

/**
 * 지난 캔들을 가져오는 곳. 시세 공급처마다 하나씩 구현한다(지금은 업비트).
 */
public interface CandleSource {

    /**
     * @param before 이 시각보다 앞에서 시작한 캔들만 가져온다. null이면 가장 최근 캔들부터다.
     * @param count  가져올 개수
     * @return 오래된 것부터 늘어놓은 캔들. count보다 적으면 더 이전 캔들이 없다는 뜻이다.
     * @throws com.example.mockbit.common.exception.ServiceUnavailableException 공급처에서 받아오지 못했을 때
     */
    List<Candle> fetch(Market market, CandleUnit unit, Instant before, int count);
}
