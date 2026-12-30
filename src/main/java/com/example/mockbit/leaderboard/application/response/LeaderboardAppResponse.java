package com.example.mockbit.leaderboard.application.response;

import java.util.List;

public record LeaderboardAppResponse(
        String period,
        String sort,
        String startAt,
        List<LeaderboardEntryAppResponse> entries
) {
}
