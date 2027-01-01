package com.example.mockbit.market.domain;

import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;

import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;

/**
 * 캔들 하나가 나타내는 시간. 화면과 주고받는 값(key)은 분 단위 숫자이고, 일봉은 1440이다.
 */
public enum CandleUnit {
    MINUTE_1(1),
    MINUTE_5(5),
    MINUTE_15(15),
    MINUTE_30(30),
    MINUTE_60(60),
    MINUTE_240(240),
    DAY(1440);

    private final int minutes;

    CandleUnit(int minutes) {
        this.minutes = minutes;
    }

    public int minutes() {
        return minutes;
    }

    public String key() {
        return String.valueOf(minutes);
    }

    public Duration duration() {
        return Duration.ofMinutes(minutes);
    }

    /** 주어진 시각이 속한 캔들의 시작 시각. 캔들은 UTC 기준으로 나뉜다(일봉은 한국 시간 09:00에 시작한다). */
    public Instant startOf(Instant time) {
        long unitMillis = duration().toMillis();
        return Instant.ofEpochMilli(Math.floorDiv(time.toEpochMilli(), unitMillis) * unitMillis);
    }

    /**
     * 요청으로 받은 값을 캔들 단위로 바꾼다. 없거나 지원하지 않는 값이면 예외다.
     */
    public static CandleUnit ofKey(String key) {
        if (key == null) {
            throw new MockBitException(MockbitErrorCode.INVALID_CANDLE_REQUEST);
        }
        String trimmed = key.trim();
        return Arrays.stream(values())
                .filter(unit -> unit.key().equals(trimmed))
                .findFirst()
                .orElseThrow(() -> new MockBitException(MockbitErrorCode.INVALID_CANDLE_REQUEST));
    }
}
