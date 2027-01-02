package com.example.mockbit.market.presentation;

import com.example.mockbit.market.application.CandleService;
import com.example.mockbit.market.application.response.CandlesAppResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 종목의 시세 조회. 로그인하지 않아도 볼 수 있다.
 * 실시간 현재가·체결·호가는 웹소켓(/ws/market)으로 보낸다.
 */
@RestController
@RequestMapping("/api/markets")
@RequiredArgsConstructor
public class MarketController {

    private final CandleService candleService;

    /**
     * 캔들을 오래된 것부터 돌려준다.
     *
     * @param unit   캔들 단위: 분 단위 숫자 1, 3, 5, 10, 15, 30, 60, 240, 1440(일봉)과 week(주봉), month(월봉)
     * @param before 캔들 시작 시각(ms). 이보다 앞에서 시작한 캔들만 준다. 차트를 왼쪽으로 넘길 때 쓴다.
     * @param count  가져올 개수. 기본 200, 최대 200
     */
    @GetMapping("/{symbol}/candles")
    public ResponseEntity<CandlesAppResponse> candles(
            @PathVariable String symbol,
            @RequestParam(required = false) String unit,
            @RequestParam(required = false) String before,
            @RequestParam(required = false) String count
    ) {
        return ResponseEntity.ok(candleService.getCandles(symbol, unit, before, count));
    }
}
