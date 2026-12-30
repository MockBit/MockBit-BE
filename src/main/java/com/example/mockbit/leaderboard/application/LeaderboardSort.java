package com.example.mockbit.leaderboard.application;

import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;

import java.util.Comparator;

/**
 * 순위 정렬 기준. 값이 같으면 다른 지표가 높은 쪽, 그래도 같으면 먼저 가입한 쪽이 앞선다.
 */
public enum LeaderboardSort {

    PROFIT_RATE(Comparator.comparing(LeaderboardEntry::profitRate).reversed()
            .thenComparing(Comparator.comparing(LeaderboardEntry::profitAmount).reversed())),
    PROFIT_AMOUNT(Comparator.comparing(LeaderboardEntry::profitAmount).reversed()
            .thenComparing(Comparator.comparing(LeaderboardEntry::profitRate).reversed()));

    private final Comparator<LeaderboardEntry> comparator;

    LeaderboardSort(Comparator<LeaderboardEntry> comparator) {
        this.comparator = comparator.thenComparing(LeaderboardEntry::userId);
    }

    public Comparator<LeaderboardEntry> comparator() {
        return comparator;
    }

    public static LeaderboardSort from(String value) {
        try {
            return valueOf(value.trim().toUpperCase());
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new MockBitException(MockbitErrorCode.INVALID_LEADERBOARD_CONDITION);
        }
    }
}
