package com.example.mockbit.suggestion;

import com.example.mockbit.common.auth.application.AdminChecker;
import com.example.mockbit.common.auth.application.AuthService;
import com.example.mockbit.common.auth.config.AuthConfig;
import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.community.application.PageQuery;
import com.example.mockbit.community.application.response.PostAuthorAppResponse;
import com.example.mockbit.suggestion.application.SuggestionAdminService;
import com.example.mockbit.suggestion.application.response.SuggestionAppResponse;
import com.example.mockbit.suggestion.application.response.SuggestionPageAppResponse;
import com.example.mockbit.suggestion.presentation.AdminSuggestionController;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AdminSuggestionController.class)
@Import({AuthConfig.class, InMemoryLoginSessionStore.class})
class AdminSuggestionControllerTest {

    private static final Long ADMIN_ID = 99L;
    private static final Long USER_ID = 1L;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AuthService authService;

    @MockBean
    private SuggestionAdminService suggestionAdminService;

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

    private SuggestionAppResponse unread() {
        return new SuggestionAppResponse(7L, "BUG", "오류 제보", "차트가 멈춰요", "NEW", "2027-01-01T03:00:00Z",
                new PostAuthorAppResponse(USER_ID, "건의왕", "/api/profile-images/default-rabbit.svg"), null, null);
    }

    private SuggestionAppResponse read() {
        return new SuggestionAppResponse(5L, "FEATURE", "기능 제안", "알림 기능", "READ", "2026-12-31T03:00:00Z",
                null, "2027-01-01T09:00:00Z", new PostAuthorAppResponse(ADMIN_ID, "관리자", null));
    }

    @Test
    void 로그인하지_않으면_건의를_볼_수_없다() throws Exception {
        mockMvc.perform(get("/api/admin/suggestions"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("TOKEN_NOT_FOUND"));
        mockMvc.perform(get("/api/admin/suggestions/7"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/admin/suggestions/7/read"))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(suggestionAdminService, adminChecker);
    }

    @Test
    void 관리자가_아닌_사용자는_건의를_볼_수_없다() throws Exception {
        mockMvc.perform(get("/api/admin/suggestions").cookie(cookieOf(USER_ID)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("ADMIN_ONLY"))
                .andExpect(jsonPath("$.message").value("관리자만 사용할 수 있습니다."));
        mockMvc.perform(get("/api/admin/suggestions/7").cookie(cookieOf(USER_ID)))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/admin/suggestions/7/read").cookie(cookieOf(USER_ID)))
                .andExpect(status().isForbidden());

        verifyNoInteractions(suggestionAdminService);
    }

    @Test
    void 로그아웃한_관리자의_토큰으로는_건의를_볼_수_없다() throws Exception {
        Cookie cookie = cookieOf(ADMIN_ID);
        authService.logout(cookie.getValue());

        mockMvc.perform(get("/api/admin/suggestions").cookie(cookie))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("LOGIN_SESSION_EXPIRED"));

        verifyNoInteractions(suggestionAdminService);
    }

    @Test
    void 관리자는_건의_목록을_읽는다() throws Exception {
        when(suggestionAdminService.getSuggestions(null, PageQuery.of(null, null)))
                .thenReturn(new SuggestionPageAppResponse(List.of(unread(), read()), "5", 4));

        mockMvc.perform(get("/api/admin/suggestions").cookie(cookieOf(ADMIN_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.suggestions.length()").value(2))
                .andExpect(jsonPath("$.suggestions[0].id").value(7))
                .andExpect(jsonPath("$.suggestions[0].category").value("BUG"))
                .andExpect(jsonPath("$.suggestions[0].categoryLabel").value("오류 제보"))
                .andExpect(jsonPath("$.suggestions[0].content").value("차트가 멈춰요"))
                .andExpect(jsonPath("$.suggestions[0].status").value("NEW"))
                .andExpect(jsonPath("$.suggestions[0].createdAt").value("2027-01-01T03:00:00Z"))
                .andExpect(jsonPath("$.suggestions[0].author.userId").value(1))
                .andExpect(jsonPath("$.suggestions[0].author.nickname").value("건의왕"))
                .andExpect(jsonPath("$.suggestions[0].author.profileImageUrl").value("/api/profile-images/default-rabbit.svg"))
                .andExpect(jsonPath("$.suggestions[0].readAt").doesNotExist())
                .andExpect(jsonPath("$.suggestions[0].readBy").doesNotExist())
                .andExpect(jsonPath("$.suggestions[1].status").value("READ"))
                .andExpect(jsonPath("$.suggestions[1].author").doesNotExist())
                .andExpect(jsonPath("$.suggestions[1].readAt").value("2027-01-01T09:00:00Z"))
                .andExpect(jsonPath("$.suggestions[1].readBy.nickname").value("관리자"))
                .andExpect(jsonPath("$.nextCursor").value("5"))
                .andExpect(jsonPath("$.newCount").value(4));
    }

    @Test
    void 목록을_읽을_때_상태와_위치와_개수를_넘긴다() throws Exception {
        when(suggestionAdminService.getSuggestions("READ", PageQuery.of("5", "10")))
                .thenReturn(new SuggestionPageAppResponse(List.of(), null, 0));

        mockMvc.perform(get("/api/admin/suggestions").param("status", "READ").param("cursor", "5").param("size", "10")
                        .cookie(cookieOf(ADMIN_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.suggestions.length()").value(0))
                .andExpect(jsonPath("$.nextCursor").doesNotExist())
                .andExpect(jsonPath("$.newCount").value(0));

        verify(suggestionAdminService).getSuggestions("READ", PageQuery.of("5", "10"));
    }

    @Test
    void 모르는_상태로_목록을_읽으면_400이다() throws Exception {
        when(suggestionAdminService.getSuggestions("DONE", PageQuery.of(null, null)))
                .thenThrow(new MockBitException(MockbitErrorCode.INVALID_FEED_CONDITION));

        mockMvc.perform(get("/api/admin/suggestions").param("status", "DONE").cookie(cookieOf(ADMIN_ID)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("INVALID_FEED_CONDITION"));
    }

    @Test
    void 관리자는_건의_한_건을_읽는다() throws Exception {
        when(suggestionAdminService.getSuggestion(7L)).thenReturn(unread());

        mockMvc.perform(get("/api/admin/suggestions/7").cookie(cookieOf(ADMIN_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(7))
                .andExpect(jsonPath("$.content").value("차트가 멈춰요"))
                .andExpect(jsonPath("$.status").value("NEW"));
    }

    @Test
    void 없는_건의를_읽으면_400이다() throws Exception {
        when(suggestionAdminService.getSuggestion(404L))
                .thenThrow(new MockBitException(MockbitErrorCode.SUGGESTION_NOT_FOUND));
        when(suggestionAdminService.markRead(ADMIN_ID, 404L))
                .thenThrow(new MockBitException(MockbitErrorCode.SUGGESTION_NOT_FOUND));

        mockMvc.perform(get("/api/admin/suggestions/404").cookie(cookieOf(ADMIN_ID)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("SUGGESTION_NOT_FOUND"))
                .andExpect(jsonPath("$.message").value("존재하지 않는 건의입니다."));
        mockMvc.perform(post("/api/admin/suggestions/404/read").cookie(cookieOf(ADMIN_ID)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("SUGGESTION_NOT_FOUND"));
    }

    @Test
    void 건의_번호가_숫자가_아니면_400이다() throws Exception {
        mockMvc.perform(get("/api/admin/suggestions/abc").cookie(cookieOf(ADMIN_ID)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("REQUEST_NOT_READABLE"));
        mockMvc.perform(post("/api/admin/suggestions/abc/read").cookie(cookieOf(ADMIN_ID)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("REQUEST_NOT_READABLE"));

        verifyNoInteractions(suggestionAdminService);
    }

    @Test
    void 읽음으로_바꿀_때는_로그인한_관리자의_번호를_넘긴다() throws Exception {
        when(suggestionAdminService.markRead(ADMIN_ID, 5L)).thenReturn(read());

        mockMvc.perform(post("/api/admin/suggestions/5/read").cookie(cookieOf(ADMIN_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(5))
                .andExpect(jsonPath("$.status").value("READ"))
                .andExpect(jsonPath("$.readAt").value("2027-01-01T09:00:00Z"))
                .andExpect(jsonPath("$.readBy.userId").value(99));

        verify(suggestionAdminService).markRead(ADMIN_ID, 5L);
    }
}
