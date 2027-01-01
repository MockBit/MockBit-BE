package com.example.mockbit.market.infrastructure.upbit;

import com.example.mockbit.market.domain.Market;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * 종목과 업비트 마켓 코드(KRW-BTC 등)를 서로 바꾼다. 업비트에서는 윈화 마켓의 시세를 받는다.
 */
final class UpbitMarketCode {

    private static final String QUOTE_PREFIX = "KRW-";

    private UpbitMarketCode() {
    }

    static String of(Market market) {
        return QUOTE_PREFIX + market.symbol();
    }

    static List<String> all() {
        return Arrays.stream(Market.values()).map(UpbitMarketCode::of).toList();
    }

    /** 거래하지 않는 종목의 코드면 비어 있다. */
    static Optional<Market> find(String code) {
        if (code == null) {
            return Optional.empty();
        }
        return Arrays.stream(Market.values())
                .filter(market -> of(market).equalsIgnoreCase(code.trim()))
                .findFirst();
    }
}
