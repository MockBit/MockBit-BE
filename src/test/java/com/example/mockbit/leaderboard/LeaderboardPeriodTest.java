package com.example.mockbit.leaderboard;

import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.leaderboard.application.LeaderboardPeriod;
import com.example.mockbit.leaderboard.application.LeaderboardSort;
import org.junit.jupiter.api.Test;

import java.time.ZoneId;
import java.time.ZonedDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LeaderboardPeriodTest {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    // 2026-12-30은 수요일이다.
    private static final ZonedDateTime NOW = ZonedDateTime.of(2026, 12, 30, 9, 30, 0, 0, SEOUL);

    @Test
    void 일간은_오늘_0시부터다() {
        assertThat(LeaderboardPeriod.DAILY.startOf(NOW)).isEqualTo(ZonedDateTime.of(2026, 12, 30, 0, 0, 0, 0, SEOUL));
    }

    @Test
    void 주간은_이번_주_월요일_0시부터다() {
        assertThat(LeaderboardPeriod.WEEKLY.startOf(NOW)).isEqualTo(ZonedDateTime.of(2026, 12, 28, 0, 0, 0, 0, SEOUL));
    }

    @Test
    void 월요일의_주간_시작은_그날_0시다() {
        ZonedDateTime monday = ZonedDateTime.of(2026, 12, 28, 0, 0, 1, 0, SEOUL);

        assertThat(LeaderboardPeriod.WEEKLY.startOf(monday)).isEqualTo(ZonedDateTime.of(2026, 12, 28, 0, 0, 0, 0, SEOUL));
    }

    @Test
    void 월간은_이번_달_1일_0시부터다() {
        assertThat(LeaderboardPeriod.MONTHLY.startOf(NOW)).isEqualTo(ZonedDateTime.of(2026, 12, 1, 0, 0, 0, 0, SEOUL));
    }

    @Test
    void 기간과_정렬_이름은_대소문자를_가리지_않는다() {
        assertThat(LeaderboardPeriod.from("weekly")).isEqualTo(LeaderboardPeriod.WEEKLY);
        assertThat(LeaderboardSort.from(" profit_amount ")).isEqualTo(LeaderboardSort.PROFIT_AMOUNT);
    }

    @Test
    void 모르는_기간이나_정렬은_거부한다() {
        assertThatThrownBy(() -> LeaderboardPeriod.from("YEARLY"))
                .isInstanceOf(MockBitException.class)
                .extracting("errorCode").isEqualTo(MockbitErrorCode.INVALID_LEADERBOARD_CONDITION);
        assertThatThrownBy(() -> LeaderboardSort.from(""))
                .isInstanceOf(MockBitException.class)
                .extracting("errorCode").isEqualTo(MockbitErrorCode.INVALID_LEADERBOARD_CONDITION);
    }
}
