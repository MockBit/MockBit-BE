package com.example.mockbit.leaderboard.presentation;

import com.example.mockbit.common.auth.Login;
import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.leaderboard.application.LeaderboardPeriod;
import com.example.mockbit.leaderboard.application.LeaderboardService;
import com.example.mockbit.leaderboard.application.LeaderboardSort;
import com.example.mockbit.leaderboard.application.response.LeaderboardAppResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/leaderboard")
public class LeaderboardController {

    private final LeaderboardService leaderboardService;

    /** 로그인 없이 볼 수 있다. 로그인한 상태면 내 순위도 함께 담는다. */
    @GetMapping
    public ResponseEntity<LeaderboardAppResponse> leaderboard(
            @RequestParam(defaultValue = "DAILY") String period,
            @RequestParam(defaultValue = "PROFIT_RATE") String sort,
            @RequestParam(required = false) String limit,
            @Login(required = false) Long userId
    ) {
        LeaderboardAppResponse response = leaderboardService.getLeaderboard(
                LeaderboardPeriod.from(period),
                LeaderboardSort.from(sort),
                parseLimit(limit),
                userId
        );
        return ResponseEntity.ok(response);
    }

    private int parseLimit(String limit) {
        if (limit == null || limit.isBlank()) {
            return LeaderboardService.DEFAULT_LIMIT;
        }
        try {
            return Integer.parseInt(limit.trim());
        } catch (NumberFormatException e) {
            throw new MockBitException(MockbitErrorCode.INVALID_LEADERBOARD_CONDITION);
        }
    }
}
