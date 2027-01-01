package com.example.mockbit.leaderboard.application.response;

import java.util.List;

/**
 * @param totalCount 이 기간 순위에 오른 사람 수
 * @param me         보는 사람의 순위. 로그아웃 상태면 null
 * @param entries    위에서부터 요청한 개수만큼의 순위
 */
public record LeaderboardAppResponse(
        String period,
        String sort,
        String startAt,
        int totalCount,
        MyRankAppResponse me,
        List<LeaderboardEntryAppResponse> entries
) {
}
