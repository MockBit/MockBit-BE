package com.example.mockbit.market.domain;

import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import lombok.Getter;

import java.util.Arrays;
import java.util.Optional;

/**
 * 거래할 수 있는 종목. 종목을 늘릴 때는 여기에 한 줄을 더한다.
 * 상수 이름(BTC)이 API·DB·시세 메시지에서 쓰는 종목 기호다.
 */
@Getter
public enum Market {
    BTC("KRW-BTC", "비트코인");

    /** 요청에 종목이 없을 때 쓰는 종목. 종목 구분이 생기기 전에 만들어진 데이터도 이 종목이다. */
    public static final Market DEFAULT = BTC;

    /** 업비트 시세를 구독할 때 쓰는 마켓 코드 */
    private final String upbitCode;
    private final String koreanName;

    Market(String upbitCode, String koreanName) {
        this.upbitCode = upbitCode;
        this.koreanName = koreanName;
    }

    public String symbol() {
        return name();
    }

    /**
     * 요청으로 받은 종목 기호를 종목으로 바꾼다. 비어 있으면 기본 종목이고, 지원하지 않는 기호면 예외다.
     */
    public static Market from(String symbol) {
        if (symbol == null || symbol.isBlank()) {
            return DEFAULT;
        }
        return find(symbol).orElseThrow(() -> new MockBitException(MockbitErrorCode.UNSUPPORTED_MARKET));
    }

    /** 저장된 값이나 메시지 키처럼 틀릴 수 있는 값을 읽을 때 쓴다. 모르는 기호면 비어 있다. */
    public static Optional<Market> find(String symbol) {
        if (symbol == null) {
            return Optional.empty();
        }
        String trimmed = symbol.trim();
        return Arrays.stream(values())
                .filter(market -> market.name().equalsIgnoreCase(trimmed))
                .findFirst();
    }

    public static Optional<Market> findByUpbitCode(String upbitCode) {
        return Arrays.stream(values())
                .filter(market -> market.upbitCode.equalsIgnoreCase(upbitCode))
                .findFirst();
    }
}
