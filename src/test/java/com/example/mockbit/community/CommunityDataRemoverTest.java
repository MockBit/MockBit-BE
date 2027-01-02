package com.example.mockbit.community;

import com.example.mockbit.community.application.CommunityDataRemover;
import com.example.mockbit.community.application.PostImageStorage;
import com.example.mockbit.community.domain.repository.CommentLikeRepository;
import com.example.mockbit.community.domain.repository.CommentRepository;
import com.example.mockbit.community.domain.repository.FollowRepository;
import com.example.mockbit.community.domain.repository.PostImageRepository;
import com.example.mockbit.community.domain.repository.PostLikeRepository;
import com.example.mockbit.community.domain.repository.PostRepository;
import com.example.mockbit.community.domain.repository.ReportRepository;
import com.example.mockbit.community.domain.repository.RepostRepository;
import com.example.mockbit.community.domain.repository.SuspensionRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

import java.util.Collection;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class CommunityDataRemoverTest {

    private final PostRepository postRepository = mock(PostRepository.class);
    private final PostLikeRepository postLikeRepository = mock(PostLikeRepository.class);
    private final RepostRepository repostRepository = mock(RepostRepository.class);
    private final CommentRepository commentRepository = mock(CommentRepository.class);
    private final CommentLikeRepository commentLikeRepository = mock(CommentLikeRepository.class);
    private final FollowRepository followRepository = mock(FollowRepository.class);
    private final ReportRepository reportRepository = mock(ReportRepository.class);
    private final SuspensionRepository suspensionRepository = mock(SuspensionRepository.class);
    private final PostImageRepository postImageRepository = mock(PostImageRepository.class);
    private final PostImageStorage postImageStorage = mock(PostImageStorage.class);
    private final CommunityDataRemover remover = new CommunityDataRemover(
            postRepository, postLikeRepository, repostRepository, commentRepository, commentLikeRepository,
            followRepository, reportRepository, suspensionRepository, postImageRepository, postImageStorage);

    @Test
    void 쓴_글에_붙인_사진은_기록을_글보다_먼저_지우고_파일도_지운다() {
        when(postImageRepository.findFileNamesByPostAuthorId(7L)).thenReturn(List.of("a.jpg", "b.png"));

        remover.removeAllOf(7L);

        InOrder order = inOrder(postImageRepository, postRepository);
        order.verify(postImageRepository).findFileNamesByPostAuthorId(7L);
        order.verify(postImageRepository).deleteByPostAuthorId(7L);
        order.verify(postRepository).deleteByAuthorId(7L);
        verify(postImageStorage).deleteAll(List.of("a.jpg", "b.png"));
    }

    @Test
    void 붙인_사진이_없으면_사진_기록과_저장소를_건드리지_않는다() {
        remover.removeAllOf(7L);

        verify(postImageRepository, never()).deleteByPostAuthorId(any());
        verifyNoInteractions(postImageStorage);
    }

    @Test
    void 남의_글에_남긴_좋아요와_리포스트는_그_글의_수를_먼저_줄인_뒤에_지운다() {
        remover.removeAllOf(7L);

        InOrder likes = inOrder(postRepository, postLikeRepository);
        likes.verify(postRepository).decreaseLikeCountsOfPostsLikedBy(7L);
        likes.verify(postLikeRepository).deleteByUserId(7L);

        InOrder reposts = inOrder(postRepository, repostRepository);
        reposts.verify(postRepository).decreaseRepostCountsOfPostsRepostedBy(7L);
        reposts.verify(repostRepository).deleteByUserId(7L);
    }

    @Test
    void 쓴_글은_거기에_달린_좋아요와_리포스트를_지운_뒤에_지우고_팔로우_관계도_지운다() {
        remover.removeAllOf(7L);

        InOrder order = inOrder(postRepository, postLikeRepository, repostRepository, followRepository);
        order.verify(postLikeRepository).deleteByPostAuthorId(7L);
        order.verify(repostRepository).deleteByPostAuthorId(7L);
        order.verify(postRepository).deleteByAuthorId(7L);
        order.verify(followRepository).deleteAllInvolving(7L);
    }

    @Test
    void 쓴_글과_댓글을_단_글의_행을_번호가_작은_것부터_맨_먼저_잠근다() {
        when(postRepository.findIdsByAuthorId(7L)).thenReturn(List.of(30L, 10L));
        when(commentRepository.findPostIdsByAuthorId(7L)).thenReturn(List.of(20L, 10L));

        remover.removeAllOf(7L);

        InOrder order = inOrder(postRepository, commentLikeRepository);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Collection<Long>> locked = ArgumentCaptor.forClass(Collection.class);
        order.verify(postRepository).findAllByIdForUpdate(locked.capture());
        order.verify(commentLikeRepository).deleteByUserId(7L);
        assertThat(locked.getValue()).containsExactly(10L, 20L, 30L);
    }

    @Test
    void 관련된_글이_없으면_글을_잠그지_않는다() {
        remover.removeAllOf(7L);

        verify(postRepository, never()).findAllByIdForUpdate(anyCollection());
    }

    @Test
    void 쓴_댓글은_답글과_좋아요를_먼저_지운_뒤에_지운다() {
        when(commentRepository.findIdsByAuthorId(7L)).thenReturn(List.of(100L, 101L));

        remover.removeAllOf(7L);

        InOrder order = inOrder(commentRepository, commentLikeRepository);
        order.verify(commentLikeRepository).deleteByUserId(7L);
        order.verify(commentLikeRepository).deleteOfRepliesOf(List.of(100L, 101L));
        order.verify(commentLikeRepository).deleteByCommentIds(List.of(100L, 101L));
        order.verify(commentRepository).deleteRepliesOf(List.of(100L, 101L));
        order.verify(commentRepository).deleteByAuthorId(7L);
    }

    @Test
    void 쓴_댓글이_없으면_댓글을_지우는_질의를_보내지_않는다() {
        when(commentRepository.findIdsByAuthorId(7L)).thenReturn(List.of());

        remover.removeAllOf(7L);

        verify(commentLikeRepository, never()).deleteOfRepliesOf(any());
        verify(commentLikeRepository, never()).deleteByCommentIds(any());
        verify(commentRepository, never()).deleteRepliesOf(any());
        verify(commentRepository, never()).deleteByAuthorId(any());
    }

    @Test
    void 쓴_글에_달린_댓글과_그_좋아요를_글보다_먼저_지운다() {
        remover.removeAllOf(7L);

        InOrder order = inOrder(commentLikeRepository, commentRepository, postRepository);
        order.verify(commentLikeRepository).deleteByPostAuthorId(7L);
        order.verify(commentRepository).deleteByPostAuthorId(7L);
        order.verify(postRepository).deleteByAuthorId(7L);
    }

    @Test
    void 낸_신고와_받은_신고와_정지_기록도_지운다() {
        remover.removeAllOf(7L);

        verify(reportRepository).deleteAllInvolving(7L);
        verify(suspensionRepository).deleteByUserId(7L);
    }
}
