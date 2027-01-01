package com.example.mockbit.suggestion;

import com.example.mockbit.common.auth.application.AuthService;
import com.example.mockbit.common.auth.config.AuthConfig;
import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.community.application.PageQuery;
import com.example.mockbit.suggestion.application.SuggestionService;
import com.example.mockbit.suggestion.application.request.SuggestionCreateAppRequest;
import com.example.mockbit.suggestion.application.response.MySuggestionAppResponse;
import com.example.mockbit.suggestion.application.response.MySuggestionPageAppResponse;
import com.example.mockbit.suggestion.application.response.SuggestionCategoriesAppResponse;
import com.example.mockbit.suggestion.application.response.SuggestionCreatedAppResponse;
import com.example.mockbit.suggestion.presentation.SuggestionController;
import com.example.mockbit.support.InMemoryLoginSessionStore;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(SuggestionController.class)
@Import({AuthConfig.class, InMemoryLoginSessionStore.class})
class SuggestionControllerTest {

    private static final Long USER_ID = 1L;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AuthService authService;

    @MockBean
    private SuggestionService suggestionService;

    private Cookie loginCookie() {
        return new Cookie(authService.getTokenName(), authService.createUserToken(USER_ID));
    }

    @Test
    void 건의_종류는_로그인_없이_읽는다() throws Exception {
        when(suggestionService.getCategories()).thenReturn(SuggestionCategoriesAppResponse.of(10));

        mockMvc.perform(get("/api/suggestions/categories"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.categories.length()").value(4))
                .andExpect(jsonPath("$.categories[0].code").value("FEATURE"))
                .andExpect(jsonPath("$.categories[0].label").value("기능 제안"))
                .andExpect(jsonPath("$.categories[1].code").value("BUG"))
                .andExpect(jsonPath("$.categories[1].label").value("오류 제보"))
                .andExpect(jsonPath("$.categories[2].code").value("INCONVENIENCE"))
                .andExpect(jsonPath("$.categories[2].label").value("불편 사항"))
                .andExpect(jsonPath("$.categories[3].code").value("OTHER"))
                .andExpect(jsonPath("$.categories[3].label").value("기타"))
                .andExpect(jsonPath("$.maxContentLength").value(1000))
                .andExpect(jsonPath("$.dailyLimit").value(10));
    }

    @Test
    void 건의를_보내면_201과_함께_건의_번호를_돌려준다() throws Exception {
        when(suggestionService.submit(USER_ID, new SuggestionCreateAppRequest("FEATURE", "알림 기능이 있으면 좋겠어요")))
                .thenReturn(new SuggestionCreatedAppResponse(77L));

        mockMvc.perform(post("/api/suggestions").cookie(loginCookie()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"category\":\"FEATURE\",\"content\":\"알림 기능이 있으면 좋겠어요\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(77));
    }

    @Test
    void 로그인하지_않으면_건의를_보낼_수_없다() throws Exception {
        mockMvc.perform(post("/api/suggestions").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"category\":\"FEATURE\",\"content\":\"내용\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("TOKEN_NOT_FOUND"));

        verifyNoInteractions(suggestionService);
    }

    @Test
    void 로그아웃한_토큰으로는_건의를_보낼_수_없다() throws Exception {
        Cookie cookie = loginCookie();
        authService.logout(cookie.getValue());

        mockMvc.perform(post("/api/suggestions").cookie(cookie).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"category\":\"FEATURE\",\"content\":\"내용\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("LOGIN_SESSION_EXPIRED"));

        verify(suggestionService, never()).submit(any(), any());
    }

    @Test
    void 받아들일_수_없는_건의는_400과_이유를_돌려준다() throws Exception {
        when(suggestionService.submit(USER_ID, new SuggestionCreateAppRequest("COMPLAINT", "내용")))
                .thenThrow(new MockBitException(MockbitErrorCode.INVALID_SUGGESTION));
        when(suggestionService.submit(USER_ID, new SuggestionCreateAppRequest("OTHER", " ")))
                .thenThrow(new MockBitException(MockbitErrorCode.SUGGESTION_CONTENT_EMPTY));
        when(suggestionService.submit(USER_ID, new SuggestionCreateAppRequest("OTHER", "너무 긴 내용")))
                .thenThrow(new MockBitException(MockbitErrorCode.SUGGESTION_CONTENT_TOO_LONG, 1000));
        when(suggestionService.submit(USER_ID, new SuggestionCreateAppRequest("OTHER", "열한 번째")))
                .thenThrow(new MockBitException(MockbitErrorCode.SUGGESTION_LIMIT_EXCEEDED, 10));

        mockMvc.perform(post("/api/suggestions").cookie(loginCookie()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"category\":\"COMPLAINT\",\"content\":\"내용\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("INVALID_SUGGESTION"))
                .andExpect(jsonPath("$.message").value("올바르지 않은 건의입니다."));
        mockMvc.perform(post("/api/suggestions").cookie(loginCookie()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"category\":\"OTHER\",\"content\":\" \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("SUGGESTION_CONTENT_EMPTY"))
                .andExpect(jsonPath("$.message").value("건의 내용을 입력해주세요."));
        mockMvc.perform(post("/api/suggestions").cookie(loginCookie()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"category\":\"OTHER\",\"content\":\"너무 긴 내용\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("SUGGESTION_CONTENT_TOO_LONG"))
                .andExpect(jsonPath("$.message").value("건의는 1000자까지 쓸 수 있습니다."));
        mockMvc.perform(post("/api/suggestions").cookie(loginCookie()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"category\":\"OTHER\",\"content\":\"열한 번째\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("SUGGESTION_LIMIT_EXCEEDED"))
                .andExpect(jsonPath("$.message").value("건의는 하루에 10건까지 보낼 수 있습니다. 내일 다시 보내주세요."));
    }

    @Test
    void 본문이_없거나_깨진_요청은_400이다() throws Exception {
        mockMvc.perform(post("/api/suggestions").cookie(loginCookie()).contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("REQUEST_NOT_READABLE"));
        mockMvc.perform(post("/api/suggestions").cookie(loginCookie()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"category\":"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("REQUEST_NOT_READABLE"));

        verify(suggestionService, never()).submit(any(), any());
    }

    @Test
    void 내가_보낸_건의를_읽는다() throws Exception {
        when(suggestionService.getMine(USER_ID, PageQuery.of(null, null))).thenReturn(new MySuggestionPageAppResponse(
                List.of(
                        new MySuggestionAppResponse(5L, "BUG", "오류 제보", "차트가 멈춰요", "NEW", "2027-01-01T03:00:00Z", null),
                        new MySuggestionAppResponse(3L, "FEATURE", "기능 제안", "알림 기능", "READ", "2026-12-31T03:00:00Z",
                                "2027-01-01T01:00:00Z")),
                "3"));

        mockMvc.perform(get("/api/suggestions/me").cookie(loginCookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.suggestions.length()").value(2))
                .andExpect(jsonPath("$.suggestions[0].id").value(5))
                .andExpect(jsonPath("$.suggestions[0].category").value("BUG"))
                .andExpect(jsonPath("$.suggestions[0].categoryLabel").value("오류 제보"))
                .andExpect(jsonPath("$.suggestions[0].content").value("차트가 멈춰요"))
                .andExpect(jsonPath("$.suggestions[0].status").value("NEW"))
                .andExpect(jsonPath("$.suggestions[0].createdAt").value("2027-01-01T03:00:00Z"))
                .andExpect(jsonPath("$.suggestions[0].readAt").doesNotExist())
                .andExpect(jsonPath("$.suggestions[1].status").value("READ"))
                .andExpect(jsonPath("$.suggestions[1].readAt").value("2027-01-01T01:00:00Z"))
                .andExpect(jsonPath("$.nextCursor").value("3"));
    }

    @Test
    void 내가_보낸_건의를_이어서_읽을_때는_위치와_개수를_넘긴다() throws Exception {
        when(suggestionService.getMine(USER_ID, PageQuery.of("3", "5")))
                .thenReturn(new MySuggestionPageAppResponse(List.of(), null));

        mockMvc.perform(get("/api/suggestions/me").param("cursor", "3").param("size", "5").cookie(loginCookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.suggestions.length()").value(0))
                .andExpect(jsonPath("$.nextCursor").doesNotExist());

        verify(suggestionService).getMine(USER_ID, PageQuery.of("3", "5"));
    }

    @Test
    void 개수가_숫자가_아니면_400이다() throws Exception {
        mockMvc.perform(get("/api/suggestions/me").param("size", "많이").cookie(loginCookie()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("INVALID_FEED_CONDITION"));
    }

    @Test
    void 로그인하지_않으면_보낸_건의를_볼_수_없다() throws Exception {
        mockMvc.perform(get("/api/suggestions/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("TOKEN_NOT_FOUND"));

        verifyNoInteractions(suggestionService);
    }
}
