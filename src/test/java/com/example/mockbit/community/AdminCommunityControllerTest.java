package com.example.mockbit.community;

import com.example.mockbit.common.auth.application.AdminChecker;
import com.example.mockbit.common.auth.application.AuthService;
import com.example.mockbit.common.auth.config.AuthConfig;
import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.community.application.ModerationService;
import com.example.mockbit.community.application.PageQuery;
import com.example.mockbit.community.application.request.ReportResolveAppRequest;
import com.example.mockbit.community.application.response.PostAuthorAppResponse;
import com.example.mockbit.community.application.response.PostImageAppResponse;
import com.example.mockbit.community.application.response.ReportAppResponse;
import com.example.mockbit.community.application.response.ReportPageAppResponse;
import com.example.mockbit.community.application.response.SuspensionAppResponse;
import com.example.mockbit.community.application.response.SuspensionPageAppResponse;
import com.example.mockbit.community.presentation.AdminCommunityController;
import com.example.mockbit.support.InMemoryLoginSessionStore;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.List;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AdminCommunityController.class)
@Import({AuthConfig.class, InMemoryLoginSessionStore.class})
class AdminCommunityControllerTest {

    private static final Long ADMIN_ID = 99L;
    private static final Long USER_ID = 1L;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AuthService authService;

    @MockBean
    private ModerationService moderationService;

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

    private MockHttpServletRequestBuilder[] everyAdminRequest() {
        return new MockHttpServletRequestBuilder[]{
                get("/api/admin/reports"),
                get("/api/admin/reports/50"),
                post("/api/admin/reports/50/resolve").contentType(MediaType.APPLICATION_JSON).content("{\"decision\":\"DISMISS\"}"),
                get("/api/admin/suspensions"),
                post("/api/admin/suspensions/600/lift"),
        };
    }

    private SuspensionAppResponse suspensionResponse(long id, boolean active) {
        return new SuspensionAppResponse(id, new PostAuthorAppResponse(2L, "바비", null), "TEMPORARY", "도배",
                "2027-01-01T03:00:00Z", "2027-01-08T03:00:00Z", active, 50L,
                new PostAuthorAppResponse(ADMIN_ID, "운영자", null), active ? null : "2027-01-02T03:00:00Z");
    }

    private ReportAppResponse reportResponse(long id, String status, String decision, List<SuspensionAppResponse> history) {
        return new ReportAppResponse(id, status, "POST", 10L, 10L, "SPAM", "스팸·광고", "같은 광고를 계속 올려요", "광고입니다",
                List.of(new PostImageAppResponse("/api/post-images/a.jpg", 1600, 900)),
                true, "2026-12-31T03:00:00Z", new PostAuthorAppResponse(USER_ID, "앨리스", null),
                new PostAuthorAppResponse(2L, "바비", null), 4, suspensionResponse(600, true), decision,
                decision == null ? null : "2027-01-01T03:00:00Z",
                decision == null ? null : new PostAuthorAppResponse(ADMIN_ID, "운영자", null), null, history);
    }

    @Test
    void 로그인하지_않으면_관리자_주소는_모두_401이다() throws Exception {
        for (MockHttpServletRequestBuilder request : everyAdminRequest()) {
            mockMvc.perform(request)
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.errorCode").value("TOKEN_NOT_FOUND"));
        }

        verifyNoInteractions(moderationService, adminChecker);
    }

    @Test
    void 관리자가_아닌_사용자에게_관리자_주소는_모두_403이다() throws Exception {
        for (MockHttpServletRequestBuilder request : everyAdminRequest()) {
            mockMvc.perform(request.cookie(cookieOf(USER_ID)))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.errorCode").value("ADMIN_ONLY"))
                    .andExpect(jsonPath("$.message").value("관리자만 사용할 수 있습니다."));
        }

        verifyNoInteractions(moderationService);
    }

    @Test
    void 로그아웃한_관리자의_토큰은_로그인이_만료됐다고_답한다() throws Exception {
        Cookie cookie = cookieOf(ADMIN_ID);
        authService.logout(cookie.getValue());

        mockMvc.perform(get("/api/admin/reports").cookie(cookie))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("LOGIN_SESSION_EXPIRED"));

        verifyNoInteractions(moderationService);
    }

    @Test
    void 관리자는_신고_목록을_읽는다() throws Exception {
        when(moderationService.getReports(null, PageQuery.of(null, null))).thenReturn(new ReportPageAppResponse(
                List.of(reportResponse(51, "PENDING", null, null), reportResponse(50, "PENDING", null, null)), "50", 12));

        mockMvc.perform(get("/api/admin/reports").cookie(cookieOf(ADMIN_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reports.length()").value(2))
                .andExpect(jsonPath("$.reports[0].id").value(51))
                .andExpect(jsonPath("$.reports[0].status").value("PENDING"))
                .andExpect(jsonPath("$.reports[0].targetType").value("POST"))
                .andExpect(jsonPath("$.reports[0].targetId").value(10))
                .andExpect(jsonPath("$.reports[0].postId").value(10))
                .andExpect(jsonPath("$.reports[0].reason").value("SPAM"))
                .andExpect(jsonPath("$.reports[0].reasonLabel").value("스팸·광고"))
                .andExpect(jsonPath("$.reports[0].detail").value("같은 광고를 계속 올려요"))
                .andExpect(jsonPath("$.reports[0].contentSnapshot").value("광고입니다"))
                .andExpect(jsonPath("$.reports[0].images.length()").value(1))
                .andExpect(jsonPath("$.reports[0].images[0].url").value("/api/post-images/a.jpg"))
                .andExpect(jsonPath("$.reports[0].images[0].width").value(1600))
                .andExpect(jsonPath("$.reports[0].images[0].height").value(900))
                .andExpect(jsonPath("$.reports[0].targetExists").value(true))
                .andExpect(jsonPath("$.reports[0].createdAt").value("2026-12-31T03:00:00Z"))
                .andExpect(jsonPath("$.reports[0].reporter.nickname").value("앨리스"))
                .andExpect(jsonPath("$.reports[0].targetUser.userId").value(2))
                .andExpect(jsonPath("$.reports[0].targetUserReportCount").value(4))
                .andExpect(jsonPath("$.reports[0].targetUserSuspension.id").value(600))
                .andExpect(jsonPath("$.reports[0].targetUserSuspension.active").value(true))
                .andExpect(jsonPath("$.reports[0].decision").doesNotExist())
                .andExpect(jsonPath("$.nextCursor").value("50"))
                .andExpect(jsonPath("$.pendingCount").value(12));
    }

    @Test
    void 신고_목록에_상태와_커서와_개수를_넘긴다() throws Exception {
        when(moderationService.getReports("RESOLVED", new PageQuery("50", 5)))
                .thenReturn(new ReportPageAppResponse(List.of(reportResponse(40, "RESOLVED", "DELETE_CONTENT", null)), null, 0));

        mockMvc.perform(get("/api/admin/reports").param("status", "RESOLVED").param("cursor", "50").param("size", "5")
                        .cookie(cookieOf(ADMIN_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reports[0].id").value(40))
                .andExpect(jsonPath("$.reports[0].decision").value("DELETE_CONTENT"))
                .andExpect(jsonPath("$.reports[0].handledBy.nickname").value("운영자"))
                .andExpect(jsonPath("$.pendingCount").value(0));
    }

    @Test
    void 관리자는_신고_한_건을_정지_기록과_함께_읽는다() throws Exception {
        when(moderationService.getReport(50L)).thenReturn(
                reportResponse(50, "PENDING", null, List.of(suspensionResponse(600, true), suspensionResponse(590, false))));
        when(moderationService.getReport(404L)).thenThrow(new MockBitException(MockbitErrorCode.REPORT_NOT_FOUND));

        mockMvc.perform(get("/api/admin/reports/50").cookie(cookieOf(ADMIN_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(50))
                .andExpect(jsonPath("$.suspensionHistory.length()").value(2))
                .andExpect(jsonPath("$.suspensionHistory[0].id").value(600))
                .andExpect(jsonPath("$.suspensionHistory[1].active").value(false))
                .andExpect(jsonPath("$.suspensionHistory[1].liftedAt").value("2027-01-02T03:00:00Z"));
        mockMvc.perform(get("/api/admin/reports/404").cookie(cookieOf(ADMIN_ID)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("REPORT_NOT_FOUND"));
    }

    @Test
    void 신고를_처리하면_처리한_관리자와_요청_내용을_그대로_넘긴다() throws Exception {
        when(moderationService.resolve(ADMIN_ID, 50L, new ReportResolveAppRequest("SUSPEND_TEMPORARY", 7, true, "도배", "세 번째 신고")))
                .thenReturn(reportResponse(50, "RESOLVED", "SUSPEND_TEMPORARY", List.of(suspensionResponse(600, true))));

        mockMvc.perform(post("/api/admin/reports/50/resolve").cookie(cookieOf(ADMIN_ID)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"decision\":\"SUSPEND_TEMPORARY\",\"days\":7,\"deleteContent\":true,"
                                + "\"reason\":\"도배\",\"note\":\"세 번째 신고\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(50))
                .andExpect(jsonPath("$.status").value("RESOLVED"))
                .andExpect(jsonPath("$.decision").value("SUSPEND_TEMPORARY"))
                .andExpect(jsonPath("$.handledAt").value("2027-01-01T03:00:00Z"));
    }

    @Test
    void 처리할_수_없는_신고는_400과_이유를_돌려준다() throws Exception {
        when(moderationService.resolve(ADMIN_ID, 50L, new ReportResolveAppRequest("DISMISS", null, null, null, null)))
                .thenThrow(new MockBitException(MockbitErrorCode.REPORT_ALREADY_HANDLED));
        when(moderationService.resolve(ADMIN_ID, 51L, new ReportResolveAppRequest("SUSPEND_PERMANENT", null, null, null, null)))
                .thenThrow(new MockBitException(MockbitErrorCode.CANNOT_SUSPEND_ADMIN));

        mockMvc.perform(post("/api/admin/reports/50/resolve").cookie(cookieOf(ADMIN_ID))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"decision\":\"DISMISS\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("REPORT_ALREADY_HANDLED"))
                .andExpect(jsonPath("$.message").value("이미 처리된 신고입니다."));
        mockMvc.perform(post("/api/admin/reports/51/resolve").cookie(cookieOf(ADMIN_ID))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"decision\":\"SUSPEND_PERMANENT\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("CANNOT_SUSPEND_ADMIN"));
    }

    @Test
    void 관리자는_정지_목록을_읽는다() throws Exception {
        when(moderationService.getSuspensions(null, PageQuery.of(null, null)))
                .thenReturn(new SuspensionPageAppResponse(List.of(suspensionResponse(600, true)), "600"));
        when(moderationService.getSuspensions("ALL", new PageQuery("600", 10)))
                .thenReturn(new SuspensionPageAppResponse(List.of(suspensionResponse(590, false)), null));

        mockMvc.perform(get("/api/admin/suspensions").cookie(cookieOf(ADMIN_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.suspensions[0].id").value(600))
                .andExpect(jsonPath("$.suspensions[0].user.nickname").value("바비"))
                .andExpect(jsonPath("$.suspensions[0].type").value("TEMPORARY"))
                .andExpect(jsonPath("$.suspensions[0].reason").value("도배"))
                .andExpect(jsonPath("$.suspensions[0].startsAt").value("2027-01-01T03:00:00Z"))
                .andExpect(jsonPath("$.suspensions[0].endsAt").value("2027-01-08T03:00:00Z"))
                .andExpect(jsonPath("$.suspensions[0].active").value(true))
                .andExpect(jsonPath("$.suspensions[0].reportId").value(50))
                .andExpect(jsonPath("$.suspensions[0].createdBy.nickname").value("운영자"))
                .andExpect(jsonPath("$.nextCursor").value("600"));
        mockMvc.perform(get("/api/admin/suspensions").param("status", "ALL").param("cursor", "600").param("size", "10")
                        .cookie(cookieOf(ADMIN_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.suspensions[0].id").value(590))
                .andExpect(jsonPath("$.suspensions[0].active").value(false));
    }

    @Test
    void 정지를_해제하면_해제한_관리자를_넘기고_해제된_정지를_돌려준다() throws Exception {
        when(moderationService.lift(ADMIN_ID, 600L)).thenReturn(suspensionResponse(600, false));
        when(moderationService.lift(ADMIN_ID, 404L)).thenThrow(new MockBitException(MockbitErrorCode.SUSPENSION_NOT_FOUND));

        mockMvc.perform(post("/api/admin/suspensions/600/lift").cookie(cookieOf(ADMIN_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(600))
                .andExpect(jsonPath("$.active").value(false))
                .andExpect(jsonPath("$.liftedAt").value("2027-01-02T03:00:00Z"));
        mockMvc.perform(post("/api/admin/suspensions/404/lift").cookie(cookieOf(ADMIN_ID)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("SUSPENSION_NOT_FOUND"));
    }

    @Test
    void 관리자_권한을_거두면_같은_토큰으로도_곧바로_막힌다() throws Exception {
        Cookie cookie = cookieOf(ADMIN_ID);
        when(moderationService.getSuspensions(null, PageQuery.of(null, null)))
                .thenReturn(new SuspensionPageAppResponse(List.of(), null));

        mockMvc.perform(get("/api/admin/suspensions").cookie(cookie)).andExpect(status().isOk());
        when(adminChecker.isAdmin(ADMIN_ID)).thenReturn(false);

        mockMvc.perform(get("/api/admin/suspensions").cookie(cookie))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("ADMIN_ONLY"));
    }
}
