package com.example.mockbit.leaderboard.application.response;

import com.example.mockbit.leaderboard.application.LeaderboardEntry;

import java.math.RoundingMode;

public record LeaderboardEntryAppResponse(
        int rank,
        Long userId,
        String nickname,
        String profitAmount,
        String profitRate,
        long tradeCount
) {

    public static LeaderboardEntryAppResponse of(int rank, LeaderboardEntry entry) {
        return new LeaderboardEntryAppResponse(
                rank,
                entry.userId(),
                entry.nickname(),
                entry.profitAmount().setScale(0, RoundingMode.HALF_UP).toPlainString(),
                entry.profitRate().setScale(2, RoundingMode.HALF_UP).toPlainString(),
                entry.tradeCount()
        );
    }
}
