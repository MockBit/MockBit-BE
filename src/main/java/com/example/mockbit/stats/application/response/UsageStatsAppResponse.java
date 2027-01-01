package com.example.mockbit.stats.application.response;

import java.util.List;

/**
 * 관리자 화면의 서비스 이용 통계.
 *
 * @param generatedAt 통계를 만든 시각(ISO-8601, UTC)
 * @param days        일별 추이에 담은 날 수
 * @param daily       오래된 날부터. 날짜는 한국 시간 기준
 */
public record UsageStatsAppResponse(
        String generatedAt,
        int days,
        Summary summary,
        List<Daily> daily
) {

    /**
     * @param visitorsToday 오늘 로그인한 상태로 서비스를 쓴 사용자 수(근사값)
     * @param visitors7d    오늘을 포함한 최근 7일 동안 한 번이라도 쓴 사용자 수
     * @param visitors30d   오늘을 포함한 최근 30일 동안 한 번이라도 쓴 사용자 수
     * @param totalTrades   체결 건수
     */
    public record Summary(
            long totalUsers,
            long newUsersToday,
            long visitorsToday,
            long visitors7d,
            long visitors30d,
            long totalPosts,
            long postsToday,
            long totalComments,
            long commentsToday,
            long totalTrades,
            long tradesToday,
            long pendingReports,
            long activeSuspensions
    ) {
    }

    public record Daily(
            String date,
            long newUsers,
            long visitors,
            long posts,
            long comments,
            long trades
    ) {
    }
}
