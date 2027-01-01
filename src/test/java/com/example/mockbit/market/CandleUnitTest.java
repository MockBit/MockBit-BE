package com.example.mockbit.market;

import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.market.domain.CandleUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CandleUnitTest {

    @Test
    void 화면이_보내는_분_단위_값으로_찾는다() {
        assertThat(CandleUnit.ofKey("1")).isEqualTo(CandleUnit.MINUTE_1);
        assertThat(CandleUnit.ofKey("5")).isEqualTo(CandleUnit.MINUTE_5);
        assertThat(CandleUnit.ofKey("15")).isEqualTo(CandleUnit.MINUTE_15);
        assertThat(CandleUnit.ofKey("30")).isEqualTo(CandleUnit.MINUTE_30);
        assertThat(CandleUnit.ofKey("60")).isEqualTo(CandleUnit.MINUTE_60);
        assertThat(CandleUnit.ofKey("240")).isEqualTo(CandleUnit.MINUTE_240);
        assertThat(CandleUnit.ofKey(" 1440 ")).isEqualTo(CandleUnit.DAY);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", " ", "0", "3", "10", "-1", "1.0", "day", "15m"})
    void 없거나_지원하지_않는_단위는_예외다(String key) {
        assertThatThrownBy(() -> CandleUnit.ofKey(key))
                .isInstanceOf(MockBitException.class)
                .extracting("errorCode").isEqualTo(MockbitErrorCode.INVALID_CANDLE_REQUEST);
    }

    @Test
    void 값은_서로_겹치지_않는다() {
        assertThat(CandleUnit.values()).extracting(CandleUnit::key).doesNotHaveDuplicates();
    }

    @Test
    void 시각이_속한_캔들의_시작_시각을_UTC_기준으로_구한다() {
        Instant time = Instant.parse("2027-01-01T13:27:52.864Z");

        assertThat(CandleUnit.MINUTE_1.startOf(time)).isEqualTo(Instant.parse("2027-01-01T13:27:00Z"));
        assertThat(CandleUnit.MINUTE_15.startOf(time)).isEqualTo(Instant.parse("2027-01-01T13:15:00Z"));
        assertThat(CandleUnit.MINUTE_240.startOf(time)).isEqualTo(Instant.parse("2027-01-01T12:00:00Z"));
        assertThat(CandleUnit.DAY.startOf(time)).isEqualTo(Instant.parse("2027-01-01T00:00:00Z"));
        assertThat(CandleUnit.MINUTE_15.startOf(Instant.parse("2027-01-01T13:15:00Z")))
                .isEqualTo(Instant.parse("2027-01-01T13:15:00Z"));
    }
}
