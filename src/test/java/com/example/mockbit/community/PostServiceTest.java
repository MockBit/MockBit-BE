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
import com.example.mockbit.community.application.PostImageStorage;
import com.example.mockbit.community.application.PostRemover;
import com.example.mockbit.community.application.PostService;
import com.example.mockbit.community.application.PostSort;
import com.example.mockbit.community.application.StoredPostImage;
import com.example.mockbit.community.application.request.PostCreateAppRequest;
import com.example.mockbit.community.application.response.PostAppResponse;
import com.example.mockbit.community.application.response.PostImageAppResponse;
import com.example.mockbit.community.application.response.PostPageAppResponse;
import com.example.mockbit.community.domain.Post;
import com.example.mockbit.community.domain.PostImage;
import com.example.mockbit.community.domain.repository.CommentLikeRepository;
import com.example.mockbit.community.domain.repository.CommentRepository;
import com.example.mockbit.community.domain.repository.PostImageRepository;
import com.example.mockbit.community.domain.repository.PostLikeRepository;
import com.example.mockbit.community.domain.repository.PostRepository;
import com.example.mockbit.community.domain.repository.RepostRepository;
import com.example.mockbit.user.application.UserReader;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.util.ReflectionTestUtils;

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
import static org.mockito.ArgumentMatchers.anyList;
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
    private PostImageRepository postImageRepository;
    private PostImageStorage postImageStorage;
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
        postImageRepository = mock(PostImageRepository.class);
        postImageStorage = mock(PostImageStorage.class);
        userReader = mock(UserReader.class);
        communityGuard = mock(CommunityGuard.class);
        latestReader = mock(PostFeedReader.class);
        when(latestReader.sort()).thenReturn(PostSort.LATEST);
        when(userReader.findAllByIds(anyCollection())).thenReturn(Map.of(1L, user(1, "앨리스"), 2L, user(2, "바비")));

        postService = postServiceWith(List.of(latestReader));
    }

    private PostService postServiceWith(List<PostFeedReader> feedReaders) {
        return new PostService(postRepository, postImageRepository, repostRepository, userReader,
                new PostAssembler(userReader, postLikeRepository, repostRepository, commentRepository, postImageRepository),
                new PostRemover(postRepository, postLikeRepository, repostRepository, commentRepository, commentLikeRepository,
                        postImageRepository, postImageStorage),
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
    void 사진이_붙은_글은_글을_저장한_뒤에_사진을_보낸_순서대로_적는다() {
        // 저장하면 번호가 붙는다.
        when(postRepository.save(any(Post.class))).thenAnswer(invocation -> {
            Post saved = invocation.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", 77L);
            return saved;
        });
        when(postImageRepository.findByPostIds(List.of(77L))).thenReturn(List.of(
                new PostImage(77L, 0, "a.jpg", 1600, 900), new PostImage(77L, 1, "b.png", 400, 400)));

        PostAppResponse response = postService.write(USER_ID, " 차트 봐 주세요 ", List.of(
                new StoredPostImage("a.jpg", 1600, 900), new StoredPostImage("b.png", 400, 400)));

        InOrder order = inOrder(userReader, communityGuard, postRepository, postImageRepository);
        order.verify(userReader).getMemberForUpdate(USER_ID);
        order.verify(communityGuard).requireNotSuspended(USER_ID);
        order.verify(postRepository).save(any(Post.class));
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<PostImage>> rows = ArgumentCaptor.forClass(List.class);
        order.verify(postImageRepository).saveAll(rows.capture());
        assertThat(rows.getValue()).extracting(PostImage::getPostId).containsExactly(77L, 77L);
        assertThat(rows.getValue()).extracting(PostImage::getSortOrder).containsExactly(0, 1);
        assertThat(rows.getValue()).extracting(PostImage::getFileName).containsExactly("a.jpg", "b.png");
        assertThat(rows.getValue()).extracting(PostImage::getWidth).containsExactly(1600, 400);
        assertThat(rows.getValue()).extracting(PostImage::getHeight).containsExactly(900, 400);
        assertThat(response.content()).isEqualTo("차트 봐 주세요");
        assertThat(response.images()).containsExactly(
                new PostImageAppResponse("/api/post-images/a.jpg", 1600, 900),
                new PostImageAppResponse("/api/post-images/b.png", 400, 400));
    }

    @Test
    void 사진이_있으면_내용이_없어도_되고_사진이_없으면_내용이_있어야_한다() {
        PostAppResponse response = postService.write(USER_ID, "  ", List.of(new StoredPostImage("a.jpg", 10, 10)));

        assertThat(response.content()).isEmpty();
        assertThatThrownBy(() -> postService.write(USER_ID, "  ", List.of()))
                .extracting("errorCode").isEqualTo(MockbitErrorCode.POST_CONTENT_EMPTY);
        assertThatThrownBy(() -> postService.write(USER_ID, "가".repeat(501), List.of(new StoredPostImage("a.jpg", 10, 10))))
                .extracting("errorCode").isEqualTo(MockbitErrorCode.POST_CONTENT_TOO_LONG);
    }

    @Test
    void 사진_없는_글은_사진을_적지_않고_응답의_사진은_빈_목록이다() {
        PostAppResponse response = postService.write(USER_ID, new PostCreateAppRequest("글"));

        assertThat(response.images()).isEmpty();
        verify(postImageRepository, never()).saveAll(anyList());
    }

    @Test
    void 글을_쓸_수_있는지는_사용자_행을_잠그지_않고_미리_확인한다() {
        postService.requireWritable(USER_ID);

        verify(userReader).getMember(USER_ID);
        verify(communityGuard).requireNotSuspended(USER_ID);
        verify(userReader, never()).getMemberForUpdate(any());

        doThrow(new ForbiddenException(MockbitErrorCode.COMMUNITY_SUSPENDED))
                .when(communityGuard).requireNotSuspended(USER_ID);
        assertThatThrownBy(() -> postService.requireWritable(USER_ID)).isInstanceOf(ForbiddenException.class);
    }

    @Test
    void 글을_지우면_사진_기록을_글보다_먼저_지우고_사진_파일도_지운다() {
        Post mine = post(10, 1, "내 글");
        when(postRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(mine));
        when(postImageRepository.findFileNamesByPostId(10L)).thenReturn(List.of("a.jpg", "b.png"));

        postService.delete(USER_ID, 10L);

        InOrder order = inOrder(postImageRepository, postRepository, postImageStorage);
        order.verify(postImageRepository).deleteByPostId(10L);
        order.verify(postRepository).delete(mine);
        order.verify(postImageStorage).deleteAll(List.of("a.jpg", "b.png"));
    }

    @Test
    void 관리자가_지워도_사진_파일을_지우고_사진이_없는_글이면_저장소를_건드리지_않는다() {
        when(postRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(post(10, 2, "밥의 글")));
        when(postRepository.findByIdForUpdate(11L)).thenReturn(Optional.of(post(11, 2, "사진 없는 글")));
        when(postImageRepository.findFileNamesByPostId(10L)).thenReturn(List.of("a.jpg"));

        postService.removeByAdmin(11L);
        verifyNoInteractions(postImageStorage);
        verify(postImageRepository, never()).deleteByPostId(any());

        postService.removeByAdmin(10L);
        verify(postImageRepository).deleteByPostId(10L);
        verify(postImageStorage).deleteAll(List.of("a.jpg"));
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
