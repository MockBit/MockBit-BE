package com.example.mockbit.leaderboard.application;

import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.time.temporal.TemporalAdjusters;

/**
 * 순위 집계 기간. 각 기간은 시작 시각부터 지금까지다.
 */
public enum LeaderboardPeriod {

    /** 오늘 0시부터 */
    DAILY {
        @Override
        LocalDate startDate(LocalDate today) {
            return today;
        }
    },
    /** 이번 주 월요일 0시부터 */
    WEEKLY {
        @Override
        LocalDate startDate(LocalDate today) {
            return today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        }
    },
    /** 이번 달 1일 0시부터 */
    MONTHLY {
        @Override
        LocalDate startDate(LocalDate today) {
            return today.withDayOfMonth(1);
        }
    };

    abstract LocalDate startDate(LocalDate today);

    public ZonedDateTime startOf(ZonedDateTime now) {
        return startDate(now.toLocalDate()).atStartOfDay(now.getZone());
    }

    public static LeaderboardPeriod from(String value) {
        try {
            return valueOf(value.trim().toUpperCase());
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new MockBitException(MockbitErrorCode.INVALID_LEADERBOARD_CONDITION);
        }
    }
}
