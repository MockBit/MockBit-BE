package com.example.mockbit.community;

import com.example.mockbit.common.exception.AuthenticationException;
import com.example.mockbit.common.exception.ForbiddenException;
import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.community.application.CommunityGuard;
import com.example.mockbit.community.application.CursorPage;
import com.example.mockbit.community.application.PageQuery;
import com.example.mockbit.community.application.PostAssembler;
import com.example.mockbit.community.application.PostFeed;
import com.example.mockbit.community.application.PostFeedReader;
import com.example.mockbit.community.application.PostFeedScope;
import com.example.mockbit.community.application.PostRemover;
import com.example.mockbit.community.application.PostService;
import com.example.mockbit.community.application.PostSort;
import com.example.mockbit.community.application.request.PostCreateAppRequest;
import com.example.mockbit.community.application.response.PostAppResponse;
import com.example.mockbit.community.application.response.PostPageAppResponse;
import com.example.mockbit.community.domain.Post;
import com.example.mockbit.community.domain.repository.CommentLikeRepository;
import com.example.mockbit.community.domain.repository.CommentRepository;
import com.example.mockbit.community.domain.repository.PostLikeRepository;
import com.example.mockbit.community.domain.repository.PostRepository;
import com.example.mockbit.community.domain.repository.RepostRepository;
import com.example.mockbit.user.application.UserReader;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.data.domain.PageRequest;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static com.example.mockbit.community.CommunityFixtures.post;
import static com.example.mockbit.community.CommunityFixtures.repost;
import static com.example.mockbit.community.CommunityFixtures.user;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class PostServiceTest {

    private static final Long USER_ID = 1L;

    private PostRepository postRepository;
    private PostLikeRepository postLikeRepository;
    private RepostRepository repostRepository;
    private CommentRepository commentRepository;
    private CommentLikeRepository commentLikeRepository;
    private UserReader userReader;
    private CommunityGuard communityGuard;
    private PostFeedReader latestReader;
    private PostService postService;

    @BeforeEach
    void setUp() {
        postRepository = mock(PostRepository.class);
        postLikeRepository = mock(PostLikeRepository.class);
        repostRepository = mock(RepostRepository.class);
        commentRepository = mock(CommentRepository.class);
        commentLikeRepository = mock(CommentLikeRepository.class);
        userReader = mock(UserReader.class);
        communityGuard = mock(CommunityGuard.class);
        latestReader = mock(PostFeedReader.class);
        when(latestReader.sort()).thenReturn(PostSort.LATEST);
        when(userReader.findAllByIds(anyCollection())).thenReturn(Map.of(1L, user(1, "앨리스"), 2L, user(2, "바비")));

        postService = postServiceWith(List.of(latestReader));
    }

    private PostService postServiceWith(List<PostFeedReader> feedReaders) {
        return new PostService(postRepository, repostRepository, userReader,
                new PostAssembler(userReader, postLikeRepository, repostRepository, commentRepository),
                new PostRemover(postRepository, postLikeRepository, repostRepository, commentRepository, commentLikeRepository),
                communityGuard, feedReaders);
    }

    @Test
    void 사용자_행을_잠그고_글을_저장한다() {
        PostAppResponse response = postService.write(USER_ID, new PostCreateAppRequest("  첫 글입니다  "));

        InOrder order = inOrder(userReader, communityGuard, postRepository);
        order.verify(userReader).getMemberForUpdate(USER_ID);
        order.verify(communityGuard).requireNotSuspended(USER_ID);
        ArgumentCaptor<Post> saved = ArgumentCaptor.forClass(Post.class);
        order.verify(postRepository).save(saved.capture());
        assertThat(saved.getValue().getAuthorId()).isEqualTo(USER_ID);
        assertThat(saved.getValue().getContent()).isEqualTo("첫 글입니다");
        assertThat(response.content()).isEqualTo("첫 글입니다");
        assertThat(response.author().nickname()).isEqualTo("앨리스");
        assertThat(response.mine()).isTrue();
    }

    @Test
    void 내용이_규칙에_맞지_않으면_아무것도_하지_않는다() {
        assertThatThrownBy(() -> postService.write(USER_ID, new PostCreateAppRequest(" ")))
                .extracting("errorCode").isEqualTo(MockbitErrorCode.POST_CONTENT_EMPTY);
        assertThatThrownBy(() -> postService.write(USER_ID, new PostCreateAppRequest("가".repeat(501))))
                .extracting("errorCode").isEqualTo(MockbitErrorCode.POST_CONTENT_TOO_LONG);

        verifyNoInteractions(userReader, postRepository, communityGuard);
    }

    @Test
    void 탈퇴한_사용자의_토큰으로는_글을_쓸_수_없다() {
        when(userReader.getMemberForUpdate(USER_ID)).thenThrow(new AuthenticationException(MockbitErrorCode.ONLY_FOR_MEMBER));

        assertThatThrownBy(() -> postService.write(USER_ID, new PostCreateAppRequest("글")))
                .isInstanceOf(AuthenticationException.class);

        verify(postRepository, never()).save(any());
    }

    @Test
    void 이용이_정지된_사용자는_글을_쓸_수_없다() {
        doThrow(new ForbiddenException(MockbitErrorCode.COMMUNITY_SUSPENDED, "커뮤니티 이용이 영구 정지되었습니다."))
                .when(communityGuard).requireNotSuspended(USER_ID);

        assertThatThrownBy(() -> postService.write(USER_ID, new PostCreateAppRequest("글")))
                .isInstanceOf(ForbiddenException.class)
                .hasMessage("커뮤니티 이용이 영구 정지되었습니다.")
                .extracting("errorCode").isEqualTo(MockbitErrorCode.COMMUNITY_SUSPENDED);

        verify(postRepository, never()).save(any());
    }

    @Test
    void 쓴_글의_응답에는_댓글_수가_담긴다() {
        when(postRepository.findById(10L)).thenReturn(Optional.of(post(10, 2, "밥의 글")));
        when(commentRepository.countByPostIds(List.of(10L))).thenReturn(List.<Object[]>of(new Object[]{10L, 3L}));

        assertThat(postService.get(null, 10L).commentCount()).isEqualTo(3);
    }

    @Test
    void 글쓴이가_지우면_좋아요와_리포스트도_함께_지운다() {
        Post mine = post(10, 1, "내 글");
        when(postRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(mine));

        postService.delete(USER_ID, 10L);

        InOrder order = inOrder(userReader, postRepository, postLikeRepository, repostRepository);
        order.verify(userReader).getMemberForUpdate(USER_ID);
        order.verify(postRepository).findByIdForUpdate(10L);
        order.verify(postLikeRepository).deleteByPostId(10L);
        order.verify(repostRepository).deleteByPostId(10L);
        order.verify(postRepository).delete(mine);
    }

    @Test
    void 글을_지우면_댓글과_댓글_좋아요를_글보다_먼저_지운다() {
        Post mine = post(10, 1, "내 글");
        when(postRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(mine));

        postService.delete(USER_ID, 10L);

        InOrder order = inOrder(commentLikeRepository, commentRepository, postRepository);
        order.verify(commentLikeRepository).deleteByPostId(10L);
        order.verify(commentRepository).deleteByPostId(10L);
        order.verify(postRepository).delete(mine);
    }

    @Test
    void 이용이_정지돼도_자기_글은_지울_수_있다() {
        doThrow(new ForbiddenException(MockbitErrorCode.COMMUNITY_SUSPENDED))
                .when(communityGuard).requireNotSuspended(USER_ID);
        Post mine = post(10, 1, "내 글");
        when(postRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(mine));

        postService.delete(USER_ID, 10L);

        verify(postRepository).delete(mine);
    }

    @Test
    void 관리자는_남의_글도_글을_잠근_뒤_달린_것들과_함께_지운다() {
        Post bobs = post(10, 2, "밥의 글");
        when(postRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(bobs));

        postService.removeByAdmin(10L);

        InOrder order = inOrder(postRepository, commentLikeRepository, commentRepository, postLikeRepository, repostRepository);
        order.verify(postRepository).findByIdForUpdate(10L);
        order.verify(commentLikeRepository).deleteByPostId(10L);
        order.verify(commentRepository).deleteByPostId(10L);
        order.verify(postLikeRepository).deleteByPostId(10L);
        order.verify(repostRepository).deleteByPostId(10L);
        order.verify(postRepository).delete(bobs);
        verifyNoInteractions(userReader);
    }

    @Test
    void 관리자가_지우려는_글이_이미_없으면_아무_일도_하지_않는다() {
        when(postRepository.findByIdForUpdate(99L)).thenReturn(Optional.empty());

        postService.removeByAdmin(99L);

        verify(postRepository, never()).delete(any());
        verifyNoInteractions(commentRepository, commentLikeRepository, postLikeRepository, repostRepository);
    }

    @Test
    void 남의_글과_없는_글은_지울_수_없다() {
        when(postRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(post(10, 2, "밥의 글")));
        when(postRepository.findByIdForUpdate(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> postService.delete(USER_ID, 10L))
                .isInstanceOf(MockBitException.class)
                .extracting("errorCode").isEqualTo(MockbitErrorCode.NOT_POST_AUTHOR);
        assertThatThrownBy(() -> postService.delete(USER_ID, 99L))
                .extracting("errorCode").isEqualTo(MockbitErrorCode.POST_NOT_FOUND);

        verify(postRepository, never()).delete(any());
        verify(postLikeRepository, never()).deleteByPostId(any());
        verify(repostRepository, never()).deleteByPostId(any());
        verify(commentRepository, never()).deleteByPostId(any());
    }

    @Test
    void 글_하나를_읽고_없으면_없다고_답한다() {
        when(postRepository.findById(10L)).thenReturn(Optional.of(post(10, 2, "밥의 글")));
        when(postRepository.findById(99L)).thenReturn(Optional.empty());

        assertThat(postService.get(null, 10L).author().nickname()).isEqualTo("바비");
        assertThatThrownBy(() -> postService.get(null, 99L))
                .extracting("errorCode").isEqualTo(MockbitErrorCode.POST_NOT_FOUND);
    }

    @Test
    void 전체_목록은_로그인_없이_읽고_다음_커서를_그대로_전한다() {
        PageQuery query = PageQuery.first(2);
        when(latestReader.read(PostFeedScope.everyone(), query))
                .thenReturn(new CursorPage<>(List.of(post(30, 1, "c"), post(20, 2, "b")), "20"));

        PostPageAppResponse response = postService.getFeed(null, PostFeed.ALL, PostSort.LATEST, query);

        assertThat(response.posts()).extracting(PostAppResponse::id).containsExactly(30L, 20L);
        assertThat(response.nextCursor()).isEqualTo("20");
    }

    @Test
    void 팔로잉_목록은_내가_팔로우한_사람의_글이고_로그인이_필요하다() {
        PageQuery query = PageQuery.first(20);
        when(latestReader.read(PostFeedScope.followedBy(USER_ID), query))
                .thenReturn(new CursorPage<>(List.of(post(20, 2, "b")), null));

        PostPageAppResponse response = postService.getFeed(USER_ID, PostFeed.FOLLOWING, PostSort.LATEST, query);

        assertThat(response.posts()).extracting(PostAppResponse::content).containsExactly("b");
        assertThat(response.nextCursor()).isNull();
        assertThatThrownBy(() -> postService.getFeed(null, PostFeed.FOLLOWING, PostSort.LATEST, query))
                .isInstanceOf(AuthenticationException.class)
                .extracting("errorCode").isEqualTo(MockbitErrorCode.ONLY_FOR_MEMBER);
    }

    @Test
    void 맡은_구현이_없는_정렬은_잘못된_조건으로_거부한다() {
        PostService withoutReaders = postServiceWith(List.of());

        assertThatThrownBy(() -> withoutReaders.getFeed(null, PostFeed.ALL, PostSort.LATEST, PageQuery.first(20)))
                .extracting("errorCode").isEqualTo(MockbitErrorCode.INVALID_FEED_CONDITION);
    }

    @Test
    void 한_사용자가_쓴_글을_읽고_없는_사용자면_없다고_답한다() {
        PageQuery query = PageQuery.first(20);
        when(latestReader.read(PostFeedScope.writtenBy(2L), query))
                .thenReturn(new CursorPage<>(List.of(post(20, 2, "b")), null));
        when(userReader.getUser(404L)).thenThrow(new MockBitException(MockbitErrorCode.USER_NOT_FOUND));

        assertThat(postService.getPostsWrittenBy(null, 2L, query).posts()).extracting(PostAppResponse::id).containsExactly(20L);
        assertThatThrownBy(() -> postService.getPostsWrittenBy(null, 404L, query))
                .extracting("errorCode").isEqualTo(MockbitErrorCode.USER_NOT_FOUND);
    }

    @Test
    void 리포스트한_글은_최근에_리포스트한_순서로_주고_커서는_리포스트_번호다() {
        when(repostRepository.findLatestByUser(2L, Long.MAX_VALUE, PageRequest.of(0, 3)))
                .thenReturn(List.of(repost(9, 10, 2), repost(8, 30, 2), repost(7, 20, 2)));
        when(postRepository.findAllById(List.of(10L, 30L))).thenReturn(List.of(post(30, 1, "c"), post(10, 1, "a")));

        PostPageAppResponse response = postService.getPostsRepostedBy(null, 2L, PageQuery.first(2));

        assertThat(response.posts()).extracting(PostAppResponse::id).containsExactly(10L, 30L);
        assertThat(response.nextCursor()).isEqualTo("8");
    }

    @Test
    void 리포스트한_글이_그사이_지워졌으면_건너뛴다() {
        when(repostRepository.findLatestByUser(2L, 8L, PageRequest.of(0, 3))).thenReturn(List.of(repost(7, 20, 2), repost(6, 10, 2)));
        when(postRepository.findAllById(List.of(20L, 10L))).thenReturn(List.of(post(10, 1, "a")));

        PostPageAppResponse response = postService.getPostsRepostedBy(null, 2L, new PageQuery("8", 2));

        assertThat(response.posts()).extracting(PostAppResponse::id).containsExactly(10L);
        assertThat(response.nextCursor()).isNull();
    }
}
