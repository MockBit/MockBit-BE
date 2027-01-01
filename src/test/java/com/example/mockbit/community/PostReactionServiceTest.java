package com.example.mockbit.community;

import com.example.mockbit.common.exception.AuthenticationException;
import com.example.mockbit.common.exception.ForbiddenException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.community.application.CommunityGuard;
import com.example.mockbit.community.application.PostReactionService;
import com.example.mockbit.community.application.response.LikeAppResponse;
import com.example.mockbit.community.application.response.RepostAppResponse;
import com.example.mockbit.community.domain.Post;
import com.example.mockbit.community.domain.PostLike;
import com.example.mockbit.community.domain.Repost;
import com.example.mockbit.community.domain.repository.PostLikeRepository;
import com.example.mockbit.community.domain.repository.PostRepository;
import com.example.mockbit.community.domain.repository.RepostRepository;
import com.example.mockbit.user.application.UserReader;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

import java.util.Optional;

import static com.example.mockbit.community.CommunityFixtures.post;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class PostReactionServiceTest {

    private static final Long USER_ID = 2L;
    private static final Long POST_ID = 10L;

    private PostRepository postRepository;
    private PostLikeRepository postLikeRepository;
    private RepostRepository repostRepository;
    private UserReader userReader;
    private CommunityGuard communityGuard;
    private EntityManager entityManager;
    private PostReactionService service;
    private Post post;

    @BeforeEach
    void setUp() {
        postRepository = mock(PostRepository.class);
        postLikeRepository = mock(PostLikeRepository.class);
        repostRepository = mock(RepostRepository.class);
        userReader = mock(UserReader.class);
        communityGuard = mock(CommunityGuard.class);
        entityManager = mock(EntityManager.class);
        service = new PostReactionService(
                postRepository, postLikeRepository, repostRepository, userReader, communityGuard, entityManager);

        post = post(POST_ID, 1, "글");
        when(postRepository.findByIdForUpdate(POST_ID)).thenReturn(Optional.of(post));
    }

    @Test
    void 좋아요를_누르면_사용자와_글을_차례로_잠근_뒤_기록을_남기고_수를_올린다() {
        LikeAppResponse response = service.like(USER_ID, POST_ID);

        InOrder order = inOrder(userReader, postRepository, entityManager, postLikeRepository);
        order.verify(userReader).getMemberForUpdate(USER_ID);
        order.verify(postRepository).findByIdForUpdate(POST_ID);
        order.verify(entityManager).refresh(post, LockModeType.PESSIMISTIC_WRITE);
        ArgumentCaptor<PostLike> saved = ArgumentCaptor.forClass(PostLike.class);
        order.verify(postLikeRepository).save(saved.capture());
        assertThat(saved.getValue().getPostId()).isEqualTo(POST_ID);
        assertThat(saved.getValue().getUserId()).isEqualTo(USER_ID);
        assertThat(response).isEqualTo(new LikeAppResponse(true, 1));
        assertThat(post.getLikeCount()).isEqualTo(1);
    }

    @Test
    void 이미_누른_좋아요를_또_눌러도_수는_그대로다() {
        post.increaseLikeCount();
        when(postLikeRepository.existsByPostIdAndUserId(POST_ID, USER_ID)).thenReturn(true);

        LikeAppResponse response = service.like(USER_ID, POST_ID);

        assertThat(response).isEqualTo(new LikeAppResponse(true, 1));
        verify(postLikeRepository, never()).save(any());
    }

    @Test
    void 좋아요를_취소하면_기록을_지우고_수를_내린다() {
        post.increaseLikeCount();
        post.increaseLikeCount();
        when(postLikeRepository.deleteByPostIdAndUserId(POST_ID, USER_ID)).thenReturn(1);

        assertThat(service.unlike(USER_ID, POST_ID)).isEqualTo(new LikeAppResponse(false, 1));
    }

    @Test
    void 누르지_않은_좋아요를_취소해도_수는_그대로다() {
        post.increaseLikeCount();
        when(postLikeRepository.deleteByPostIdAndUserId(POST_ID, USER_ID)).thenReturn(0);

        assertThat(service.unlike(USER_ID, POST_ID)).isEqualTo(new LikeAppResponse(false, 1));
    }

    @Test
    void 리포스트하면_기록을_남기고_수를_올리며_또_해도_그대로다() {
        RepostAppResponse first = service.repost(USER_ID, POST_ID);
        when(repostRepository.existsByPostIdAndUserId(POST_ID, USER_ID)).thenReturn(true);
        RepostAppResponse again = service.repost(USER_ID, POST_ID);

        ArgumentCaptor<Repost> saved = ArgumentCaptor.forClass(Repost.class);
        verify(repostRepository).save(saved.capture());
        assertThat(saved.getValue().getPostId()).isEqualTo(POST_ID);
        assertThat(saved.getValue().getUserId()).isEqualTo(USER_ID);
        assertThat(first).isEqualTo(new RepostAppResponse(true, 1));
        assertThat(again).isEqualTo(new RepostAppResponse(true, 1));
    }

    @Test
    void 리포스트를_취소하면_수를_내리고_하지_않은_리포스트를_취소해도_그대로다() {
        post.increaseRepostCount();
        when(repostRepository.deleteByPostIdAndUserId(POST_ID, USER_ID)).thenReturn(1, 0);

        assertThat(service.undoRepost(USER_ID, POST_ID)).isEqualTo(new RepostAppResponse(false, 0));
        assertThat(service.undoRepost(USER_ID, POST_ID)).isEqualTo(new RepostAppResponse(false, 0));
    }

    @Test
    void 자기_글에도_좋아요와_리포스트를_할_수_있다() {
        assertThat(service.like(1L, POST_ID).liked()).isTrue();
        assertThat(service.repost(1L, POST_ID).reposted()).isTrue();
    }

    @Test
    void 없는_글에는_아무것도_남기지_않는다() {
        when(postRepository.findByIdForUpdate(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.like(USER_ID, 99L)).extracting("errorCode").isEqualTo(MockbitErrorCode.POST_NOT_FOUND);
        assertThatThrownBy(() -> service.unlike(USER_ID, 99L)).extracting("errorCode").isEqualTo(MockbitErrorCode.POST_NOT_FOUND);
        assertThatThrownBy(() -> service.repost(USER_ID, 99L)).extracting("errorCode").isEqualTo(MockbitErrorCode.POST_NOT_FOUND);
        assertThatThrownBy(() -> service.undoRepost(USER_ID, 99L)).extracting("errorCode").isEqualTo(MockbitErrorCode.POST_NOT_FOUND);

        verifyNoInteractions(postLikeRepository, repostRepository);
    }

    @Test
    void 탈퇴한_사용자의_토큰으로는_글을_잠그기도_전에_거부한다() {
        when(userReader.getMemberForUpdate(USER_ID)).thenThrow(new AuthenticationException(MockbitErrorCode.ONLY_FOR_MEMBER));

        assertThatThrownBy(() -> service.like(USER_ID, POST_ID)).isInstanceOf(AuthenticationException.class);
        assertThatThrownBy(() -> service.repost(USER_ID, POST_ID)).isInstanceOf(AuthenticationException.class);

        verifyNoInteractions(postRepository, postLikeRepository, repostRepository);
    }

    @Test
    void 이용이_정지된_사용자는_좋아요와_리포스트를_남길_수_없다() {
        doThrow(new ForbiddenException(MockbitErrorCode.COMMUNITY_SUSPENDED))
                .when(communityGuard).requireNotSuspended(USER_ID);

        assertThatThrownBy(() -> service.like(USER_ID, POST_ID))
                .isInstanceOf(ForbiddenException.class)
                .extracting("errorCode").isEqualTo(MockbitErrorCode.COMMUNITY_SUSPENDED);
        assertThatThrownBy(() -> service.repost(USER_ID, POST_ID))
                .isInstanceOf(ForbiddenException.class)
                .extracting("errorCode").isEqualTo(MockbitErrorCode.COMMUNITY_SUSPENDED);

        verify(postLikeRepository, never()).save(any());
        verify(repostRepository, never()).save(any());
        assertThat(post.getLikeCount()).isZero();
        assertThat(post.getRepostCount()).isZero();
    }

    @Test
    void 이용이_정지돼도_좋아요와_리포스트를_취소할_수는_있다() {
        doThrow(new ForbiddenException(MockbitErrorCode.COMMUNITY_SUSPENDED))
                .when(communityGuard).requireNotSuspended(USER_ID);
        post.increaseLikeCount();
        post.increaseRepostCount();
        when(postLikeRepository.deleteByPostIdAndUserId(POST_ID, USER_ID)).thenReturn(1);
        when(repostRepository.deleteByPostIdAndUserId(POST_ID, USER_ID)).thenReturn(1);

        assertThat(service.unlike(USER_ID, POST_ID)).isEqualTo(new LikeAppResponse(false, 0));
        assertThat(service.undoRepost(USER_ID, POST_ID)).isEqualTo(new RepostAppResponse(false, 0));
    }

    @Test
    void 정지_여부는_사용자와_글을_잠근_뒤에_확인한다() {
        service.like(USER_ID, POST_ID);

        InOrder order = inOrder(userReader, postRepository, communityGuard, postLikeRepository);
        order.verify(userReader).getMemberForUpdate(USER_ID);
        order.verify(postRepository).findByIdForUpdate(POST_ID);
        order.verify(communityGuard).requireNotSuspended(USER_ID);
        order.verify(postLikeRepository).save(any());
    }
}
