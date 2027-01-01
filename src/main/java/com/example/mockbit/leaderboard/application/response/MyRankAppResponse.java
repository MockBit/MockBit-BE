package com.example.mockbit.leaderboard.application.response;

import com.example.mockbit.leaderboard.application.LeaderboardEntry;
import com.example.mockbit.user.application.ProfileImageUrl;
import com.example.mockbit.user.domain.User;

import java.math.RoundingMode;

/**
 * 보는 사람 본인의 순위.
 *
 * @param rank 전체에서의 순위. 이 기간에 닫은 포지션이 없어 순위에 오르지 못했으면 null
 */
public record MyRankAppResponse(
        Integer rank,
        Long userId,
        String nickname,
        String profileImageUrl,
        String profitAmount,
        String profitRate,
        long tradeCount
) {
    public static MyRankAppResponse ranked(int rank, LeaderboardEntry entry, String profileImageUrl) {
        return new MyRankAppResponse(
                rank,
                entry.userId(),
                entry.nickname(),
                profileImageUrl,
                entry.profitAmount().setScale(0, RoundingMode.HALF_UP).toPlainString(),
                entry.profitRate().setScale(2, RoundingMode.HALF_UP).toPlainString(),
                entry.tradeCount()
        );
    }

    public static MyRankAppResponse unranked(User user) {
        return new MyRankAppResponse(
                null,
                user.getId(),
                user.getNickname().getValue(),
                ProfileImageUrl.of(user),
                "0",
                "0.00",
                0
        );
    }
}
