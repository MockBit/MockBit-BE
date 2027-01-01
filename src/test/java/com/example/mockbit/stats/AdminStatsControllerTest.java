package com.example.mockbit.stats;

import com.example.mockbit.common.auth.application.AdminChecker;
import com.example.mockbit.common.auth.application.AuthService;
import com.example.mockbit.common.auth.config.AuthConfig;
import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.stats.application.UsageStatsService;
import com.example.mockbit.stats.application.response.UsageStatsAppResponse;
import com.example.mockbit.stats.application.response.UsageStatsAppResponse.Daily;
import com.example.mockbit.stats.application.response.UsageStatsAppResponse.Summary;
import com.example.mockbit.stats.presentation.AdminStatsController;
import com.example.mockbit.support.InMemoryLoginSessionStore;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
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

@WebMvcTest(AdminStatsController.class)
@Import({AuthConfig.class, InMemoryLoginSessionStore.class})
class AdminStatsControllerTest {

    private static final Long ADMIN_ID = 99L;
    private static final Long USER_ID = 1L;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AuthService authService;

    @MockBean
    private UsageStatsService usageStatsService;

    @MockBean
    private AdminChecker adminChecker;

    @BeforeEach
    void setUp() {
        when(adminChecker.isAdmin(ADMIN_ID)).thenReturn(true);
        when(adminChecker.isAdmin(USER_ID)).thenReturn(false);
    }

    private Cookie cookieOf(Long userId) {
        return new Cookie(authService.getTokenName(), authService.createUserToken(userId));
    }

    private UsageStatsAppResponse stats(int days) {
        return new UsageStatsAppResponse("2027-01-01T03:00:00Z", days,
                new Summary(1200, 1, 15, 70, 210, 340, 2, 560, 3, 7800, 4, 5, 6),
                List.of(new Daily("2026-12-31", 2, 9, 0, 1, 1), new Daily("2027-01-01", 1, 15, 2, 3, 4)));
    }

    @Test
    void 로그인하지_않으면_통계를_볼_수_없다() throws Exception {
        mockMvc.perform(get("/api/admin/stats"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("TOKEN_NOT_FOUND"));

        verifyNoInteractions(usageStatsService, adminChecker);
    }

    @Test
    void 관리자가_아닌_사용자는_통계를_볼_수_없다() throws Exception {
        mockMvc.perform(get("/api/admin/stats").cookie(cookieOf(USER_ID)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("ADMIN_ONLY"))
                .andExpect(jsonPath("$.message").value("관리자만 사용할 수 있습니다."));
        mockMvc.perform(get("/api/admin/stats").param("days", "7").cookie(cookieOf(USER_ID)))
                .andExpect(status().isForbidden());

        verifyNoInteractions(usageStatsService);
    }

    @Test
    void 로그아웃한_관리자의_토큰으로는_통계를_볼_수_없다() throws Exception {
        Cookie cookie = cookieOf(ADMIN_ID);
        authService.logout(cookie.getValue());

        mockMvc.perform(get("/api/admin/stats").cookie(cookie))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("LOGIN_SESSION_EXPIRED"));

        verifyNoInteractions(usageStatsService);
    }

    @Test
    void 관리자는_기간을_생략하고_통계를_읽는다() throws Exception {
        when(usageStatsService.getStats(null)).thenReturn(stats(30));

        mockMvc.perform(get("/api/admin/stats").cookie(cookieOf(ADMIN_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.generatedAt").value("2027-01-01T03:00:00Z"))
                .andExpect(jsonPath("$.days").value(30))
                .andExpect(jsonPath("$.summary.totalUsers").value(1200))
                .andExpect(jsonPath("$.summary.newUsersToday").value(1))
                .andExpect(jsonPath("$.summary.visitorsToday").value(15))
                .andExpect(jsonPath("$.summary.visitors7d").value(70))
                .andExpect(jsonPath("$.summary.visitors30d").value(210))
                .andExpect(jsonPath("$.summary.totalPosts").value(340))
                .andExpect(jsonPath("$.summary.postsToday").value(2))
                .andExpect(jsonPath("$.summary.totalComments").value(560))
                .andExpect(jsonPath("$.summary.commentsToday").value(3))
                .andExpect(jsonPath("$.summary.totalTrades").value(7800))
                .andExpect(jsonPath("$.summary.tradesToday").value(4))
                .andExpect(jsonPath("$.summary.pendingReports").value(5))
                .andExpect(jsonPath("$.summary.activeSuspensions").value(6))
                .andExpect(jsonPath("$.daily.length()").value(2))
                .andExpect(jsonPath("$.daily[0].date").value("2026-12-31"))
                .andExpect(jsonPath("$.daily[0].newUsers").value(2))
                .andExpect(jsonPath("$.daily[0].visitors").value(9))
                .andExpect(jsonPath("$.daily[1].date").value("2027-01-01"))
                .andExpect(jsonPath("$.daily[1].posts").value(2))
                .andExpect(jsonPath("$.daily[1].comments").value(3))
                .andExpect(jsonPath("$.daily[1].trades").value(4));
    }

    @Test
    void 고른_기간을_그대로_넘긴다() throws Exception {
        when(usageStatsService.getStats("7")).thenReturn(stats(7));

        mockMvc.perform(get("/api/admin/stats").param("days", "7").cookie(cookieOf(ADMIN_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.days").value(7));

        verify(usageStatsService).getStats("7");
    }

    @Test
    void 틀린_기간은_400과_이유를_돌려준다() throws Exception {
        when(usageStatsService.getStats("365")).thenThrow(new MockBitException(MockbitErrorCode.INVALID_STATS_CONDITION));

        mockMvc.perform(get("/api/admin/stats").param("days", "365").cookie(cookieOf(ADMIN_ID)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("INVALID_STATS_CONDITION"))
                .andExpect(jsonPath("$.message").value("올바르지 않은 통계 조회 조건입니다."));
    }
}
