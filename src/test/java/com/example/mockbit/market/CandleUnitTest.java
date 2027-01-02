package com.example.mockbit.market;

import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.market.domain.CandleUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CandleUnitTest {

    @Test
    void 화면이_보내는_값으로_찾는다() {
        assertThat(CandleUnit.ofKey("1")).isEqualTo(CandleUnit.MINUTE_1);
        assertThat(CandleUnit.ofKey("3")).isEqualTo(CandleUnit.MINUTE_3);
        assertThat(CandleUnit.ofKey("5")).isEqualTo(CandleUnit.MINUTE_5);
        assertThat(CandleUnit.ofKey("10")).isEqualTo(CandleUnit.MINUTE_10);
        assertThat(CandleUnit.ofKey("15")).isEqualTo(CandleUnit.MINUTE_15);
        assertThat(CandleUnit.ofKey("30")).isEqualTo(CandleUnit.MINUTE_30);
        assertThat(CandleUnit.ofKey("60")).isEqualTo(CandleUnit.MINUTE_60);
        assertThat(CandleUnit.ofKey("240")).isEqualTo(CandleUnit.MINUTE_240);
        assertThat(CandleUnit.ofKey(" 1440 ")).isEqualTo(CandleUnit.DAY);
        assertThat(CandleUnit.ofKey("week")).isEqualTo(CandleUnit.WEEK);
        assertThat(CandleUnit.ofKey(" month ")).isEqualTo(CandleUnit.MONTH);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", " ", "0", "2", "7", "120", "10080", "-1", "1.0", "day", "15m", "WEEK", "weeks", "1W", "1M", "year"})
    void 없거나_지원하지_않는_단위는_예외다(String key) {
        assertThatThrownBy(() -> CandleUnit.ofKey(key))
                .isInstanceOf(MockBitException.class)
                .extracting("errorCode").isEqualTo(MockbitErrorCode.INVALID_CANDLE_REQUEST);
    }

    @Test
    void 값은_서로_겹치지_않는다() {
        assertThat(CandleUnit.values()).extracting(CandleUnit::key).doesNotHaveDuplicates();
    }

    @ParameterizedTest
    @EnumSource(CandleUnit.class)
    void 값으로_찾으면_같은_단위가_나온다(CandleUnit unit) {
        assertThat(CandleUnit.ofKey(unit.key())).isEqualTo(unit);
    }

    @Test
    void 시각이_속한_캔들의_시작_시각을_UTC_기준으로_구한다() {
        // 2027-01-01은 금요일이다.
        Instant time = Instant.parse("2027-01-01T13:27:52.864Z");

        assertThat(CandleUnit.MINUTE_1.startOf(time)).isEqualTo(Instant.parse("2027-01-01T13:27:00Z"));
        assertThat(CandleUnit.MINUTE_3.startOf(time)).isEqualTo(Instant.parse("2027-01-01T13:27:00Z"));
        assertThat(CandleUnit.MINUTE_10.startOf(time)).isEqualTo(Instant.parse("2027-01-01T13:20:00Z"));
        assertThat(CandleUnit.MINUTE_15.startOf(time)).isEqualTo(Instant.parse("2027-01-01T13:15:00Z"));
        assertThat(CandleUnit.MINUTE_240.startOf(time)).isEqualTo(Instant.parse("2027-01-01T12:00:00Z"));
        assertThat(CandleUnit.DAY.startOf(time)).isEqualTo(Instant.parse("2027-01-01T00:00:00Z"));
        assertThat(CandleUnit.WEEK.startOf(time)).isEqualTo(Instant.parse("2026-12-28T00:00:00Z"));
        assertThat(CandleUnit.MONTH.startOf(time)).isEqualTo(Instant.parse("2027-01-01T00:00:00Z"));
    }

    @ParameterizedTest
    @EnumSource(CandleUnit.class)
    void 캔들의_시작_시각은_그_캔들에_속한다(CandleUnit unit) {
        Instant start = unit.startOf(Instant.parse("2027-01-01T13:27:52.864Z"));

        assertThat(unit.startOf(start)).isEqualTo(start);
        assertThat(unit.startOf(start.minusMillis(1))).isBefore(start);
        assertThat(unit.startOfNext(start.minusMillis(1))).isEqualTo(start);
    }

    @ParameterizedTest
    @CsvSource({
            // 월요일 00:00에 시작해 일요일 끝까지가 한 주다.
            "2026-12-28T00:00:00Z, 2026-12-28T00:00:00Z",
            "2026-12-27T23:59:59.999Z, 2026-12-21T00:00:00Z",
            "2027-01-03T23:59:59.999Z, 2026-12-28T00:00:00Z",
            "2027-01-04T00:00:00Z, 2027-01-04T00:00:00Z",
            // 1970-01-01은 목요일이다.
            "1970-01-01T00:00:00Z, 1969-12-29T00:00:00Z",
    })
    void 주봉은_월요일에_시작한다(String time, String start) {
        assertThat(CandleUnit.WEEK.startOf(Instant.parse(time))).isEqualTo(Instant.parse(start));
    }

    @ParameterizedTest
    @CsvSource({
            "2026-12-31T23:59:59.999Z, 2026-12-01T00:00:00Z",
            "2027-01-01T00:00:00Z, 2027-01-01T00:00:00Z",
            "2028-02-29T12:00:00Z, 2028-02-01T00:00:00Z",
            "2027-03-31T23:59:59Z, 2027-03-01T00:00:00Z",
    })
    void 월봉은_1일에_시작한다(String time, String start) {
        assertThat(CandleUnit.MONTH.startOf(Instant.parse(time))).isEqualTo(Instant.parse(start));
    }

    @Test
    void 다음_캔들의_시작_시각을_구한다() {
        Instant time = Instant.parse("2027-01-01T13:27:52.864Z");

        assertThat(CandleUnit.MINUTE_1.startOfNext(time)).isEqualTo(Instant.parse("2027-01-01T13:28:00Z"));
        assertThat(CandleUnit.MINUTE_15.startOfNext(time)).isEqualTo(Instant.parse("2027-01-01T13:30:00Z"));
        assertThat(CandleUnit.MINUTE_240.startOfNext(time)).isEqualTo(Instant.parse("2027-01-01T16:00:00Z"));
        assertThat(CandleUnit.DAY.startOfNext(time)).isEqualTo(Instant.parse("2027-01-02T00:00:00Z"));
        assertThat(CandleUnit.WEEK.startOfNext(time)).isEqualTo(Instant.parse("2027-01-04T00:00:00Z"));
        assertThat(CandleUnit.MONTH.startOfNext(time)).isEqualTo(Instant.parse("2027-02-01T00:00:00Z"));
    }

    @Test
    void 캔들이_시작하는_시각의_다음_캔들은_한_칸_뒤다() {
        assertThat(CandleUnit.MINUTE_15.startOfNext(Instant.parse("2027-01-01T13:15:00Z")))
                .isEqualTo(Instant.parse("2027-01-01T13:30:00Z"));
        assertThat(CandleUnit.WEEK.startOfNext(Instant.parse("2026-12-28T00:00:00Z")))
                .isEqualTo(Instant.parse("2027-01-04T00:00:00Z"));
        assertThat(CandleUnit.MONTH.startOfNext(Instant.parse("2026-12-01T00:00:00Z")))
                .isEqualTo(Instant.parse("2027-01-01T00:00:00Z"));
    }

    @Test
    void 달의_길이가_달라도_다음_달_1일로_넘어간다() {
        assertThat(CandleUnit.MONTH.startOfNext(Instant.parse("2028-02-15T00:00:00Z")))
                .isEqualTo(Instant.parse("2028-03-01T00:00:00Z"));
        assertThat(CandleUnit.MONTH.startOfNext(Instant.parse("2027-02-28T23:59:59Z")))
                .isEqualTo(Instant.parse("2027-03-01T00:00:00Z"));
        assertThat(CandleUnit.MONTH.startOfNext(Instant.parse("2027-01-31T10:00:00Z")))
                .isEqualTo(Instant.parse("2027-02-01T00:00:00Z"));
    }
}
