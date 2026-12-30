package com.example.mockbit.leaderboard;

import com.example.mockbit.common.auth.config.AuthConfig;
import com.example.mockbit.leaderboard.application.LeaderboardPeriod;
import com.example.mockbit.leaderboard.application.LeaderboardService;
import com.example.mockbit.leaderboard.application.LeaderboardSort;
import com.example.mockbit.leaderboard.application.response.LeaderboardAppResponse;
import com.example.mockbit.leaderboard.application.response.LeaderboardEntryAppResponse;
import com.example.mockbit.leaderboard.presentation.LeaderboardController;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(LeaderboardController.class)
@Import(AuthConfig.class)
class LeaderboardControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private LeaderboardService leaderboardService;

    @Test
    void 로그인_없이_순위를_조회한다() throws Exception {
        when(leaderboardService.getLeaderboard(LeaderboardPeriod.WEEKLY, LeaderboardSort.PROFIT_AMOUNT, 10))
                .thenReturn(new LeaderboardAppResponse("WEEKLY", "PROFIT_AMOUNT", "2026-12-28T00:00:00+09:00",
                        List.of(new LeaderboardEntryAppResponse(1, 3L, "small", "50000", "10.00", 2))));

        mockMvc.perform(get("/api/leaderboard").param("period", "weekly").param("sort", "PROFIT_AMOUNT").param("limit", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.period").value("WEEKLY"))
                .andExpect(jsonPath("$.sort").value("PROFIT_AMOUNT"))
                .andExpect(jsonPath("$.startAt").value("2026-12-28T00:00:00+09:00"))
                .andExpect(jsonPath("$.entries[0].rank").value(1))
                .andExpect(jsonPath("$.entries[0].userId").value(3))
                .andExpect(jsonPath("$.entries[0].nickname").value("small"))
                .andExpect(jsonPath("$.entries[0].profitAmount").value("50000"))
                .andExpect(jsonPath("$.entries[0].profitRate").value("10.00"))
                .andExpect(jsonPath("$.entries[0].tradeCount").value(2));
    }

    @Test
    void 조건을_생략하면_일간_수익률_상위_50명이다() throws Exception {
        when(leaderboardService.getLeaderboard(LeaderboardPeriod.DAILY, LeaderboardSort.PROFIT_RATE, 50))
                .thenReturn(new LeaderboardAppResponse("DAILY", "PROFIT_RATE", "2026-12-30T00:00:00+09:00", List.of()));

        mockMvc.perform(get("/api/leaderboard"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.entries").isEmpty());

        verify(leaderboardService).getLeaderboard(LeaderboardPeriod.DAILY, LeaderboardSort.PROFIT_RATE, 50);
    }

    @Test
    void 모르는_기간_정렬_개수는_400으로_거부한다() throws Exception {
        mockMvc.perform(get("/api/leaderboard").param("period", "YEARLY"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("INVALID_LEADERBOARD_CONDITION"));
        mockMvc.perform(get("/api/leaderboard").param("sort", "BALANCE"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("INVALID_LEADERBOARD_CONDITION"));
        mockMvc.perform(get("/api/leaderboard").param("limit", "many"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("INVALID_LEADERBOARD_CONDITION"));

        verifyNoInteractions(leaderboardService);
    }
}
