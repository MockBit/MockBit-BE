package com.example.mockbit.market.domain;

import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.TemporalAdjusters;
import java.util.Arrays;

/**
 * 캔들 하나가 나타내는 시간. 화면과 주고받는 값(key)은 분봉과 일봉이 분 단위 숫자이고(일봉은 1440), 주봉은 week, 월봉은 month다.
 * <p>
 * 캔들은 UTC 기준으로 나뉜다. 일봉은 00:00(한국 시간 09:00), 주봉은 월요일 00:00, 월봉은 1일 00:00에 시작한다.
 */
public enum CandleUnit {
    MINUTE_1(1),
    MINUTE_3(3),
    MINUTE_5(5),
    MINUTE_10(10),
    MINUTE_15(15),
    MINUTE_30(30),
    MINUTE_60(60),
    MINUTE_240(240),
    DAY(1440),
    WEEK("week") {
        @Override
        public Instant startOf(Instant time) {
            return startOfDay(utcDate(time).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)));
        }

        @Override
        public Instant startOfNext(Instant time) {
            return startOfDay(utcDate(time).with(TemporalAdjusters.next(DayOfWeek.MONDAY)));
        }
    },
    MONTH("month") {
        @Override
        public Instant startOf(Instant time) {
            return startOfDay(utcDate(time).withDayOfMonth(1));
        }

        @Override
        public Instant startOfNext(Instant time) {
            return startOfDay(utcDate(time).withDayOfMonth(1).plusMonths(1));
        }
    };

    private final String key;
    /** 캔들의 길이. 주봉과 월봉은 달력으로 나누므로 없다. */
    private final Duration length;

    CandleUnit(int minutes) {
        this.key = String.valueOf(minutes);
        this.length = Duration.ofMinutes(minutes);
    }

    CandleUnit(String key) {
        this.key = key;
        this.length = null;
    }

    public String key() {
        return key;
    }

    /** 주어진 시각이 속한 캔들의 시작 시각. */
    public Instant startOf(Instant time) {
        long unitMillis = length.toMillis();
        return Instant.ofEpochMilli(Math.floorDiv(time.toEpochMilli(), unitMillis) * unitMillis);
    }

    /** 주어진 시각이 속한 캔들 바로 다음 캔들의 시작 시각. */
    public Instant startOfNext(Instant time) {
        return startOf(time).plus(length);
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

    private static LocalDate utcDate(Instant time) {
        return time.atOffset(ZoneOffset.UTC).toLocalDate();
    }

    private static Instant startOfDay(LocalDate date) {
        return date.atStartOfDay(ZoneOffset.UTC).toInstant();
    }
}
