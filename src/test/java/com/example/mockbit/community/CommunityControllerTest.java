package com.example.mockbit.community;

import com.example.mockbit.common.auth.application.AuthService;
import com.example.mockbit.common.auth.config.AuthConfig;
import com.example.mockbit.common.exception.AuthenticationException;
import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.community.application.CommunityProfileService;
import com.example.mockbit.community.application.FollowService;
import com.example.mockbit.community.application.PageQuery;
import com.example.mockbit.community.application.PostFeed;
import com.example.mockbit.community.application.PostImageService;
import com.example.mockbit.community.application.PostReactionService;
import com.example.mockbit.community.application.PostService;
import com.example.mockbit.community.application.PostSort;
import com.example.mockbit.community.application.request.PostCreateAppRequest;
import com.example.mockbit.community.application.request.PostImageUpload;
import com.example.mockbit.community.application.response.CommunityProfileAppResponse;
import com.example.mockbit.community.application.response.CommunityUserAppResponse;
import com.example.mockbit.community.application.response.CommunityUserPageAppResponse;
import com.example.mockbit.community.application.response.FollowAppResponse;
import com.example.mockbit.community.application.response.LikeAppResponse;
import com.example.mockbit.community.application.response.PostAppResponse;
import com.example.mockbit.community.application.response.PostAuthorAppResponse;
import com.example.mockbit.community.application.response.PostImageAppResponse;
import com.example.mockbit.community.application.response.PostPageAppResponse;
import com.example.mockbit.community.application.response.RepostAppResponse;
import com.example.mockbit.community.presentation.CommunityUserController;
import com.example.mockbit.community.presentation.PostController;
import com.example.mockbit.support.InMemoryLoginSessionStore;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest({PostController.class, CommunityUserController.class})
@Import({AuthConfig.class, InMemoryLoginSessionStore.class})
class CommunityControllerTest {

    private static final Long USER_ID = 1L;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AuthService authService;

    @MockBean
    private PostService postService;

    @MockBean
    private PostReactionService postReactionService;

    @MockBean
    private PostImageService postImageService;

    @MockBean
    private FollowService followService;

    @MockBean
    private CommunityProfileService communityProfileService;

    private Cookie loginCookie() {
        return new Cookie(authService.getTokenName(), authService.createUserToken(USER_ID));
    }

    private PostAppResponse postResponse(long id, boolean liked) {
        return new PostAppResponse(id, "글 " + id,
                List.of(new PostImageAppResponse("/api/post-images/a.jpg", 1600, 900),
                        new PostImageAppResponse("/api/post-images/b.png", 300, 400)),
                "2026-12-31T03:00:00Z",
                new PostAuthorAppResponse(2L, "바비", "/api/profile-images/b.jpg"), 3, 1, 6, liked, false, false);
    }

    @Test
    void 로그인_없이_글_목록을_읽는다() throws Exception {
        when(postService.getFeed(null, PostFeed.ALL, PostSort.LATEST, PageQuery.of(null, null)))
                .thenReturn(new PostPageAppResponse(List.of(postResponse(30, false), postResponse(20, false)), "20"));

        mockMvc.perform(get("/api/community/posts"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.posts[0].id").value(30))
                .andExpect(jsonPath("$.posts[0].content").value("글 30"))
                .andExpect(jsonPath("$.posts[0].images.length()").value(2))
                .andExpect(jsonPath("$.posts[0].images[0].url").value("/api/post-images/a.jpg"))
                .andExpect(jsonPath("$.posts[0].images[0].width").value(1600))
                .andExpect(jsonPath("$.posts[0].images[0].height").value(900))
                .andExpect(jsonPath("$.posts[0].images[1].url").value("/api/post-images/b.png"))
                .andExpect(jsonPath("$.posts[0].createdAt").value("2026-12-31T03:00:00Z"))
                .andExpect(jsonPath("$.posts[0].author.userId").value(2))
                .andExpect(jsonPath("$.posts[0].author.nickname").value("바비"))
                .andExpect(jsonPath("$.posts[0].author.profileImageUrl").value("/api/profile-images/b.jpg"))
                .andExpect(jsonPath("$.posts[0].likeCount").value(3))
                .andExpect(jsonPath("$.posts[0].repostCount").value(1))
                .andExpect(jsonPath("$.posts[0].commentCount").value(6))
                .andExpect(jsonPath("$.posts[0].liked").value(false))
                .andExpect(jsonPath("$.posts[0].reposted").value(false))
                .andExpect(jsonPath("$.posts[0].mine").value(false))
                .andExpect(jsonPath("$.nextCursor").value("20"));
    }

    @Test
    void 로그인한_상태로_읽으면_보는_사람과_조건을_넘긴다() throws Exception {
        when(postService.getFeed(USER_ID, PostFeed.FOLLOWING, PostSort.LATEST, new PageQuery("20", 5)))
                .thenReturn(new PostPageAppResponse(List.of(postResponse(10, true)), null));

        mockMvc.perform(get("/api/community/posts").cookie(loginCookie())
                        .param("feed", "following").param("sort", "latest").param("cursor", "20").param("size", "5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.posts[0].liked").value(true))
                .andExpect(jsonPath("$.nextCursor").isEmpty());
    }

    @Test
    void 토큰이_틀리면_로그아웃_상태로_읽는다() throws Exception {
        when(postService.getFeed(null, PostFeed.ALL, PostSort.LATEST, PageQuery.of(null, null)))
                .thenReturn(new PostPageAppResponse(List.of(), null));

        mockMvc.perform(get("/api/community/posts").cookie(new Cookie(authService.getTokenName(), "broken")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.posts").isEmpty());
    }

    @Test
    void 로그아웃_상태로_팔로잉_목록을_읽으면_401이다() throws Exception {
        when(postService.getFeed(null, PostFeed.FOLLOWING, PostSort.LATEST, PageQuery.of(null, null)))
                .thenThrow(new AuthenticationException(MockbitErrorCode.ONLY_FOR_MEMBER));

        mockMvc.perform(get("/api/community/posts").param("feed", "FOLLOWING"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("ONLY_FOR_MEMBER"));
    }

    @Test
    void 모르는_조건은_400으로_거부한다() throws Exception {
        for (String[] param : new String[][]{{"sort", "POPULAR"}, {"feed", "MINE"}, {"size", "0"}, {"size", "many"}}) {
            mockMvc.perform(get("/api/community/posts").param(param[0], param[1]))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errorCode").value("INVALID_FEED_CONDITION"));
        }
        mockMvc.perform(get("/api/community/posts/abc"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(postService);
    }

    @Test
    void 글_하나를_로그인_없이_읽는다() throws Exception {
        when(postService.get(null, 30L)).thenReturn(postResponse(30, false));
        when(postService.get(null, 99L)).thenThrow(new MockBitException(MockbitErrorCode.POST_NOT_FOUND));

        mockMvc.perform(get("/api/community/posts/30"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(30));
        mockMvc.perform(get("/api/community/posts/99"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("POST_NOT_FOUND"));
    }

    @Test
    void 로그인하고_글을_쓰면_201이다() throws Exception {
        when(postService.write(USER_ID, new PostCreateAppRequest("첫 글"))).thenReturn(postResponse(31, false));

        mockMvc.perform(post("/api/community/posts").cookie(loginCookie())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"첫 글\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(31));
    }

    @Test
    void 사진을_붙여_쓰면_내용과_사진을_보낸_순서대로_넘기고_201이다() throws Exception {
        when(postImageService.writePost(eq(USER_ID), eq("차트 봐 주세요"), anyList())).thenReturn(postResponse(32, false));

        mockMvc.perform(multipart("/api/community/posts")
                        .file(new MockMultipartFile("images", "first.jpg", "image/jpeg", new byte[]{1, 2, 3}))
                        .file(new MockMultipartFile("images", "second.png", "image/png", new byte[]{4, 5}))
                        .param("content", "차트 봐 주세요")
                        .cookie(loginCookie()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(32))
                .andExpect(jsonPath("$.images[0].url").value("/api/post-images/a.jpg"));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<PostImageUpload>> uploads = ArgumentCaptor.forClass(List.class);
        verify(postImageService).writePost(eq(USER_ID), eq("차트 봐 주세요"), uploads.capture());
        assertThat(uploads.getValue()).extracting(PostImageUpload::size).containsExactly(3L, 2L);
        assertThat(uploads.getValue().get(0).content().get()).containsExactly(1, 2, 3);
        assertThat(uploads.getValue().get(1).content().get()).containsExactly(4, 5);
        verifyNoInteractions(postService);
    }

    @Test
    void 사진만_보내거나_사진_없이_폼으로_보내도_받는다() throws Exception {
        when(postImageService.writePost(eq(USER_ID), any(), anyList())).thenReturn(postResponse(33, false));

        mockMvc.perform(multipart("/api/community/posts")
                        .file(new MockMultipartFile("images", "only.jpg", "image/jpeg", new byte[]{1}))
                        .cookie(loginCookie()))
                .andExpect(status().isCreated());
        mockMvc.perform(multipart("/api/community/posts").param("content", "글만").cookie(loginCookie()))
                .andExpect(status().isCreated());

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<PostImageUpload>> uploads = ArgumentCaptor.forClass(List.class);
        verify(postImageService).writePost(eq(USER_ID), eq(null), uploads.capture());
        assertThat(uploads.getValue()).hasSize(1);
        verify(postImageService).writePost(USER_ID, "글만", List.of());
    }

    @Test
    void 사진이_규칙에_맞지_않으면_이유를_알려_준다() throws Exception {
        when(postImageService.writePost(eq(USER_ID), any(), anyList()))
                .thenThrow(new MockBitException(MockbitErrorCode.POST_IMAGE_TOO_MANY, 4))
                .thenThrow(new MockBitException(MockbitErrorCode.POST_IMAGE_TOO_LARGE, 5L))
                .thenThrow(new MockBitException(MockbitErrorCode.POST_IMAGE_TYPE_NOT_SUPPORTED));
        String[][] expected = {
                {"POST_IMAGE_TOO_MANY", "사진은 4장까지 붙일 수 있습니다."},
                {"POST_IMAGE_TOO_LARGE", "사진은 한 장에 5MB 이하만 올릴 수 있습니다."},
                {"POST_IMAGE_TYPE_NOT_SUPPORTED", "사진은 JPEG, PNG, GIF 형식만 올릴 수 있습니다."},
        };

        for (String[] error : expected) {
            mockMvc.perform(multipart("/api/community/posts")
                            .file(new MockMultipartFile("images", "a.jpg", "image/jpeg", new byte[]{1}))
                            .cookie(loginCookie()))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errorCode").value(error[0]))
                    .andExpect(jsonPath("$.message").value(error[1]));
        }
    }

    @Test
    void 내용이_규칙에_맞지_않으면_이유를_알려_준다() throws Exception {
        when(postService.write(USER_ID, new PostCreateAppRequest(null)))
                .thenThrow(new MockBitException(MockbitErrorCode.POST_CONTENT_EMPTY));

        mockMvc.perform(post("/api/community/posts").cookie(loginCookie())
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("POST_CONTENT_EMPTY"))
                .andExpect(jsonPath("$.message").value("글 내용을 입력해주세요."));
    }

    @Test
    void 글을_지우면_204이고_남의_글이면_이유를_알려_준다() throws Exception {
        doThrow(new MockBitException(MockbitErrorCode.NOT_POST_AUTHOR)).when(postService).delete(USER_ID, 40L);

        mockMvc.perform(delete("/api/community/posts/30").cookie(loginCookie()))
                .andExpect(status().isNoContent());
        mockMvc.perform(delete("/api/community/posts/40").cookie(loginCookie()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("NOT_POST_AUTHOR"));

        verify(postService).delete(USER_ID, 30L);
    }

    @Test
    void 좋아요와_리포스트를_누르고_취소한다() throws Exception {
        when(postReactionService.like(USER_ID, 30L)).thenReturn(new LikeAppResponse(true, 4));
        when(postReactionService.unlike(USER_ID, 30L)).thenReturn(new LikeAppResponse(false, 3));
        when(postReactionService.repost(USER_ID, 30L)).thenReturn(new RepostAppResponse(true, 2));
        when(postReactionService.undoRepost(USER_ID, 30L)).thenReturn(new RepostAppResponse(false, 1));

        mockMvc.perform(put("/api/community/posts/30/like").cookie(loginCookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.liked").value(true)).andExpect(jsonPath("$.likeCount").value(4));
        mockMvc.perform(delete("/api/community/posts/30/like").cookie(loginCookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.liked").value(false)).andExpect(jsonPath("$.likeCount").value(3));
        mockMvc.perform(put("/api/community/posts/30/repost").cookie(loginCookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reposted").value(true)).andExpect(jsonPath("$.repostCount").value(2));
        mockMvc.perform(delete("/api/community/posts/30/repost").cookie(loginCookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reposted").value(false)).andExpect(jsonPath("$.repostCount").value(1));
    }

    @Test
    void 로그아웃_상태에서는_쓰기_지우기_좋아요_리포스트_팔로우가_모두_401이다() throws Exception {
        mockMvc.perform(post("/api/community/posts").contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"글\"}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(multipart("/api/community/posts")
                        .file(new MockMultipartFile("images", "a.jpg", "image/jpeg", new byte[]{1})).param("content", "글"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(delete("/api/community/posts/30")).andExpect(status().isUnauthorized());
        mockMvc.perform(put("/api/community/posts/30/like")).andExpect(status().isUnauthorized());
        mockMvc.perform(delete("/api/community/posts/30/like")).andExpect(status().isUnauthorized());
        mockMvc.perform(put("/api/community/posts/30/repost")).andExpect(status().isUnauthorized());
        mockMvc.perform(delete("/api/community/posts/30/repost")).andExpect(status().isUnauthorized());
        mockMvc.perform(put("/api/community/users/2/follow")).andExpect(status().isUnauthorized());
        mockMvc.perform(delete("/api/community/users/2/follow")).andExpect(status().isUnauthorized());
        mockMvc.perform(put("/api/community/posts/30/like").cookie(new Cookie(authService.getTokenName(), "broken")))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(postService, postImageService, postReactionService, followService);
    }

    @Test
    void 프로필과_그_사람의_글과_리포스트를_로그인_없이_읽는다() throws Exception {
        when(communityProfileService.getProfile(null, 2L))
                .thenReturn(new CommunityProfileAppResponse(2L, "바비", null, 12, 5, 3, false, false));
        when(postService.getPostsWrittenBy(null, 2L, new PageQuery("50", 10)))
                .thenReturn(new PostPageAppResponse(List.of(postResponse(30, false)), "30"));
        when(postService.getPostsRepostedBy(null, 2L, PageQuery.of(null, null)))
                .thenReturn(new PostPageAppResponse(List.of(postResponse(7, false)), null));

        mockMvc.perform(get("/api/community/users/2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(2))
                .andExpect(jsonPath("$.nickname").value("바비"))
                .andExpect(jsonPath("$.profileImageUrl").isEmpty())
                .andExpect(jsonPath("$.postCount").value(12))
                .andExpect(jsonPath("$.followerCount").value(5))
                .andExpect(jsonPath("$.followingCount").value(3))
                .andExpect(jsonPath("$.following").value(false))
                .andExpect(jsonPath("$.me").value(false));
        mockMvc.perform(get("/api/community/users/2/posts").param("cursor", "50").param("size", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.posts[0].id").value(30))
                .andExpect(jsonPath("$.nextCursor").value("30"));
        mockMvc.perform(get("/api/community/users/2/reposts"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.posts[0].id").value(7));
    }

    @Test
    void 로그인하고_프로필을_보면_보는_사람을_넘긴다() throws Exception {
        when(communityProfileService.getProfile(USER_ID, 2L))
                .thenReturn(new CommunityProfileAppResponse(2L, "바비", null, 12, 5, 3, true, false));

        mockMvc.perform(get("/api/community/users/2").cookie(loginCookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.following").value(true));
    }

    @Test
    void 없는_사용자의_프로필은_이유를_알려_준다() throws Exception {
        when(communityProfileService.getProfile(any(), any())).thenThrow(new MockBitException(MockbitErrorCode.USER_NOT_FOUND));

        mockMvc.perform(get("/api/community/users/404"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("USER_NOT_FOUND"));
    }

    @Test
    void 팔로우하고_취소한다() throws Exception {
        when(followService.follow(USER_ID, 2L)).thenReturn(new FollowAppResponse(true, 6));
        when(followService.unfollow(USER_ID, 2L)).thenReturn(new FollowAppResponse(false, 5));
        when(followService.follow(USER_ID, USER_ID)).thenThrow(new MockBitException(MockbitErrorCode.CANNOT_FOLLOW_SELF));

        mockMvc.perform(put("/api/community/users/2/follow").cookie(loginCookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.following").value(true)).andExpect(jsonPath("$.followerCount").value(6));
        mockMvc.perform(delete("/api/community/users/2/follow").cookie(loginCookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.following").value(false)).andExpect(jsonPath("$.followerCount").value(5));
        mockMvc.perform(put("/api/community/users/1/follow").cookie(loginCookie()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("CANNOT_FOLLOW_SELF"));
    }

    @Test
    void 팔로워와_팔로잉_목록을_로그인_없이_읽는다() throws Exception {
        when(followService.getFollowers(null, 2L, PageQuery.of(null, null)))
                .thenReturn(new CommunityUserPageAppResponse(
                        List.of(new CommunityUserAppResponse(3L, "캐럴", "/api/profile-images/c.png", false, false)), "9"));
        when(followService.getFollowings(USER_ID, 2L, new PageQuery("9", 1)))
                .thenReturn(new CommunityUserPageAppResponse(
                        List.of(new CommunityUserAppResponse(1L, "앨리스", null, false, true)), null));

        mockMvc.perform(get("/api/community/users/2/followers"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.users[0].userId").value(3))
                .andExpect(jsonPath("$.users[0].nickname").value("캐럴"))
                .andExpect(jsonPath("$.users[0].profileImageUrl").value("/api/profile-images/c.png"))
                .andExpect(jsonPath("$.users[0].following").value(false))
                .andExpect(jsonPath("$.users[0].me").value(false))
                .andExpect(jsonPath("$.nextCursor").value("9"));
        mockMvc.perform(get("/api/community/users/2/following").cookie(loginCookie()).param("cursor", "9").param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.users[0].me").value(true))
                .andExpect(jsonPath("$.nextCursor").isEmpty());
    }
}
