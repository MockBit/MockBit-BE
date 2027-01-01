package com.example.mockbit.community;

import com.example.mockbit.common.auth.application.AuthService;
import com.example.mockbit.common.auth.config.AuthConfig;
import com.example.mockbit.common.exception.ForbiddenException;
import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.community.application.CommentService;
import com.example.mockbit.community.application.PageQuery;
import com.example.mockbit.community.application.request.CommentCreateAppRequest;
import com.example.mockbit.community.application.response.CommentAppResponse;
import com.example.mockbit.community.application.response.CommentPageAppResponse;
import com.example.mockbit.community.application.response.LikeAppResponse;
import com.example.mockbit.community.application.response.PostAuthorAppResponse;
import com.example.mockbit.community.presentation.CommentController;
import com.example.mockbit.support.InMemoryLoginSessionStore;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.List;

import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(CommentController.class)
@Import({AuthConfig.class, InMemoryLoginSessionStore.class})
class CommentControllerTest {

    private static final Long USER_ID = 1L;
    private static final Long POST_ID = 10L;
    private static final Long COMMENT_ID = 100L;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AuthService authService;

    @MockBean
    private CommentService commentService;

    private Cookie loginCookie() {
        return new Cookie(authService.getTokenName(), authService.createUserToken(USER_ID));
    }

    private CommentAppResponse commentResponse(long id, Long parentId, boolean mine) {
        return new CommentAppResponse(id, POST_ID, parentId, "댓글 " + id, "2026-12-31T03:00:00Z",
                new PostAuthorAppResponse(2L, "바비", "/api/profile-images/default-rabbit.svg"), 3, true, 2, mine);
    }

    @Test
    void 로그인_없이_글의_댓글을_읽는다() throws Exception {
        when(commentService.getComments(null, POST_ID, PageQuery.of(null, null))).thenReturn(
                new CommentPageAppResponse(List.of(commentResponse(100, null, false), commentResponse(103, null, false)), "103"));

        mockMvc.perform(get("/api/community/posts/10/comments"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.comments.length()").value(2))
                .andExpect(jsonPath("$.comments[0].id").value(100))
                .andExpect(jsonPath("$.comments[0].postId").value(10))
                .andExpect(jsonPath("$.comments[0].parentId").doesNotExist())
                .andExpect(jsonPath("$.comments[0].content").value("댓글 100"))
                .andExpect(jsonPath("$.comments[0].createdAt").value("2026-12-31T03:00:00Z"))
                .andExpect(jsonPath("$.comments[0].author.userId").value(2))
                .andExpect(jsonPath("$.comments[0].author.nickname").value("바비"))
                .andExpect(jsonPath("$.comments[0].author.profileImageUrl").value("/api/profile-images/default-rabbit.svg"))
                .andExpect(jsonPath("$.comments[0].likeCount").value(3))
                .andExpect(jsonPath("$.comments[0].liked").value(true))
                .andExpect(jsonPath("$.comments[0].replyCount").value(2))
                .andExpect(jsonPath("$.comments[0].mine").value(false))
                .andExpect(jsonPath("$.nextCursor").value("103"));
    }

    @Test
    void 로그인한_상태로_읽으면_보는_사람과_커서와_개수를_넘긴다() throws Exception {
        when(commentService.getComments(USER_ID, POST_ID, new PageQuery("103", 5)))
                .thenReturn(new CommentPageAppResponse(List.of(commentResponse(107, null, true)), null));

        mockMvc.perform(get("/api/community/posts/10/comments").param("cursor", "103").param("size", "5").cookie(loginCookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.comments[0].id").value(107))
                .andExpect(jsonPath("$.comments[0].mine").value(true))
                .andExpect(jsonPath("$.nextCursor").doesNotExist());
    }

    @Test
    void 만료된_토큰으로_읽어도_로그아웃_상태로_읽는다() throws Exception {
        Cookie cookie = loginCookie();
        authService.logout(cookie.getValue());
        when(commentService.getComments(null, POST_ID, PageQuery.of(null, null)))
                .thenReturn(new CommentPageAppResponse(List.of(), null));

        mockMvc.perform(get("/api/community/posts/10/comments").cookie(cookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.comments.length()").value(0));
    }

    @Test
    void 없는_글의_댓글과_틀린_개수는_400으로_답한다() throws Exception {
        when(commentService.getComments(null, 99L, PageQuery.of(null, null)))
                .thenThrow(new MockBitException(MockbitErrorCode.POST_NOT_FOUND));

        mockMvc.perform(get("/api/community/posts/99/comments"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("POST_NOT_FOUND"));
        mockMvc.perform(get("/api/community/posts/10/comments").param("size", "0"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("INVALID_FEED_CONDITION"));
    }

    @Test
    void 댓글의_답글을_읽는다() throws Exception {
        when(commentService.getReplies(USER_ID, COMMENT_ID, new PageQuery("101", 20)))
                .thenReturn(new CommentPageAppResponse(List.of(commentResponse(104, COMMENT_ID, false)), null));
        when(commentService.getReplies(null, 999L, PageQuery.of(null, null)))
                .thenThrow(new MockBitException(MockbitErrorCode.COMMENT_NOT_FOUND));

        mockMvc.perform(get("/api/community/comments/100/replies").param("cursor", "101").cookie(loginCookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.comments[0].id").value(104))
                .andExpect(jsonPath("$.comments[0].parentId").value(100));
        mockMvc.perform(get("/api/community/comments/999/replies"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("COMMENT_NOT_FOUND"));
    }

    @Test
    void 댓글을_쓰면_201과_함께_쓴_댓글을_돌려준다() throws Exception {
        when(commentService.write(USER_ID, POST_ID, new CommentCreateAppRequest("좋은 글이네요", null)))
                .thenReturn(commentResponse(500, null, true));

        mockMvc.perform(post("/api/community/posts/10/comments").cookie(loginCookie())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"좋은 글이네요\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(500))
                .andExpect(jsonPath("$.mine").value(true));
    }

    @Test
    void 답글을_쓰면_부모_댓글_번호를_함께_넘긴다() throws Exception {
        when(commentService.write(USER_ID, POST_ID, new CommentCreateAppRequest("답글입니다", COMMENT_ID)))
                .thenReturn(commentResponse(501, COMMENT_ID, true));

        mockMvc.perform(post("/api/community/posts/10/comments").cookie(loginCookie())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"답글입니다\",\"parentId\":100}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(501))
                .andExpect(jsonPath("$.parentId").value(100));
    }

    @Test
    void 내용이_틀린_댓글은_400과_이유를_돌려준다() throws Exception {
        when(commentService.write(USER_ID, POST_ID, new CommentCreateAppRequest(" ", null)))
                .thenThrow(new MockBitException(MockbitErrorCode.COMMENT_CONTENT_EMPTY));

        mockMvc.perform(post("/api/community/posts/10/comments").cookie(loginCookie())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"content\":\" \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("COMMENT_CONTENT_EMPTY"))
                .andExpect(jsonPath("$.message").value("댓글 내용을 입력해주세요."));
    }

    @Test
    void 이용이_정지된_사용자가_댓글을_쓰면_403과_정지_안내를_돌려준다() throws Exception {
        when(commentService.write(USER_ID, POST_ID, new CommentCreateAppRequest("댓글", null)))
                .thenThrow(new ForbiddenException(MockbitErrorCode.COMMUNITY_SUSPENDED,
                        "커뮤니티 이용이 정지되었습니다. (2027-01-08 12:00까지)"));

        mockMvc.perform(post("/api/community/posts/10/comments").cookie(loginCookie())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"댓글\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("COMMUNITY_SUSPENDED"))
                .andExpect(jsonPath("$.message").value("커뮤니티 이용이 정지되었습니다. (2027-01-08 12:00까지)"));
    }

    @Test
    void 댓글을_지우면_내용_없이_204로_답한다() throws Exception {
        mockMvc.perform(delete("/api/community/comments/100").cookie(loginCookie()))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));

        verify(commentService).delete(USER_ID, COMMENT_ID);
    }

    @Test
    void 남의_댓글을_지우려_하면_400으로_답한다() throws Exception {
        doThrow(new MockBitException(MockbitErrorCode.NOT_COMMENT_AUTHOR)).when(commentService).delete(USER_ID, COMMENT_ID);

        mockMvc.perform(delete("/api/community/comments/100").cookie(loginCookie()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("NOT_COMMENT_AUTHOR"));
    }

    @Test
    void 댓글에_좋아요를_누르고_취소한다() throws Exception {
        when(commentService.like(USER_ID, COMMENT_ID)).thenReturn(new LikeAppResponse(true, 4));
        when(commentService.unlike(USER_ID, COMMENT_ID)).thenReturn(new LikeAppResponse(false, 3));

        mockMvc.perform(put("/api/community/comments/100/like").cookie(loginCookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.liked").value(true))
                .andExpect(jsonPath("$.likeCount").value(4));
        mockMvc.perform(delete("/api/community/comments/100/like").cookie(loginCookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.liked").value(false))
                .andExpect(jsonPath("$.likeCount").value(3));
    }

    @Test
    void 이용이_정지된_사용자가_좋아요를_누르면_403으로_답한다() throws Exception {
        when(commentService.like(USER_ID, COMMENT_ID)).thenThrow(
                new ForbiddenException(MockbitErrorCode.COMMUNITY_SUSPENDED, "커뮤니티 이용이 영구 정지되었습니다."));

        mockMvc.perform(put("/api/community/comments/100/like").cookie(loginCookie()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("COMMUNITY_SUSPENDED"))
                .andExpect(jsonPath("$.message").value("커뮤니티 이용이 영구 정지되었습니다."));
    }

    @Test
    void 로그인하지_않으면_쓰기와_지우기와_좋아요는_401이다() throws Exception {
        MockHttpServletRequestBuilder[] requests = {
                post("/api/community/posts/10/comments").contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"댓글\"}"),
                delete("/api/community/comments/100"),
                put("/api/community/comments/100/like"),
                delete("/api/community/comments/100/like"),
        };

        for (MockHttpServletRequestBuilder request : requests) {
            mockMvc.perform(request)
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.errorCode").value("TOKEN_NOT_FOUND"));
        }

        verifyNoInteractions(commentService);
    }

    @Test
    void 로그아웃한_토큰으로_댓글을_쓰면_로그인이_만료됐다고_알린다() throws Exception {
        Cookie cookie = loginCookie();
        authService.logout(cookie.getValue());

        mockMvc.perform(post("/api/community/posts/10/comments").cookie(cookie)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"댓글\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("LOGIN_SESSION_EXPIRED"));

        verifyNoInteractions(commentService);
    }
}
