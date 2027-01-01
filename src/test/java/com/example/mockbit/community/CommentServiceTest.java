package com.example.mockbit.community;

import com.example.mockbit.common.exception.AuthenticationException;
import com.example.mockbit.common.exception.ForbiddenException;
import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.community.application.CommentAssembler;
import com.example.mockbit.community.application.CommentService;
import com.example.mockbit.community.application.CommunityGuard;
import com.example.mockbit.community.application.PageQuery;
import com.example.mockbit.community.application.request.CommentCreateAppRequest;
import com.example.mockbit.community.application.response.CommentAppResponse;
import com.example.mockbit.community.application.response.CommentPageAppResponse;
import com.example.mockbit.community.application.response.LikeAppResponse;
import com.example.mockbit.community.domain.Comment;
import com.example.mockbit.community.domain.CommentLike;
import com.example.mockbit.community.domain.repository.CommentLikeRepository;
import com.example.mockbit.community.domain.repository.CommentRepository;
import com.example.mockbit.community.domain.repository.PostRepository;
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

import static com.example.mockbit.community.CommunityFixtures.comment;
import static com.example.mockbit.community.CommunityFixtures.post;
import static com.example.mockbit.community.CommunityFixtures.user;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class CommentServiceTest {

    private static final Long USER_ID = 1L;
    private static final Long OTHER_ID = 2L;
    private static final Long POST_ID = 10L;
    private static final Long OTHER_POST_ID = 11L;
    private static final Long COMMENT_ID = 100L;
    private static final Long REPLY_ID = 101L;
    private static final Long NEW_COMMENT_ID = 500L;

    private CommentRepository commentRepository;
    private CommentLikeRepository commentLikeRepository;
    private PostRepository postRepository;
    private UserReader userReader;
    private CommunityGuard communityGuard;
    private CommentService service;

    @BeforeEach
    void setUp() {
        commentRepository = mock(CommentRepository.class);
        commentLikeRepository = mock(CommentLikeRepository.class);
        postRepository = mock(PostRepository.class);
        userReader = mock(UserReader.class);
        communityGuard = mock(CommunityGuard.class);
        service = new CommentService(commentRepository, commentLikeRepository, postRepository, userReader, communityGuard,
                new CommentAssembler(userReader, commentRepository, commentLikeRepository));

        when(userReader.findAllByIds(anyCollection())).thenReturn(Map.of(1L, user(1, "앨리스"), 2L, user(2, "바비")));
        when(postRepository.findByIdForUpdate(POST_ID)).thenReturn(Optional.of(post(POST_ID, OTHER_ID, "밥의 글")));
        when(postRepository.findByIdForUpdate(OTHER_POST_ID)).thenReturn(Optional.of(post(OTHER_POST_ID, OTHER_ID, "밥의 다른 글")));
        when(postRepository.existsById(POST_ID)).thenReturn(true);
        // 저장하면 번호가 붙는다.
        when(commentRepository.save(any(Comment.class))).thenAnswer(invocation -> {
            Comment saved = invocation.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", NEW_COMMENT_ID);
            return saved;
        });

        Comment topLevel = comment(COMMENT_ID, POST_ID, OTHER_ID, null, "밥의 댓글");
        Comment reply = comment(REPLY_ID, POST_ID, USER_ID, COMMENT_ID, "앨리스의 답글");
        when(commentRepository.findById(COMMENT_ID)).thenReturn(Optional.of(topLevel));
        when(commentRepository.findByIdForUpdate(COMMENT_ID)).thenReturn(Optional.of(topLevel));
        when(commentRepository.findById(REPLY_ID)).thenReturn(Optional.of(reply));
        when(commentRepository.findByIdForUpdate(REPLY_ID)).thenReturn(Optional.of(reply));
        when(commentRepository.existsById(COMMENT_ID)).thenReturn(true);
    }

    private void suspend(Long userId) {
        doThrow(new ForbiddenException(MockbitErrorCode.COMMUNITY_SUSPENDED, "커뮤니티 이용이 영구 정지되었습니다."))
                .when(communityGuard).requireNotSuspended(userId);
    }

    private Comment savedComment() {
        ArgumentCaptor<Comment> saved = ArgumentCaptor.forClass(Comment.class);
        verify(commentRepository).save(saved.capture());
        return saved.getValue();
    }

    /* 쓰기 */

    @Test
    void 사용자와_글을_차례로_잠그고_정지_여부를_확인한_뒤_댓글을_저장한다() {
        CommentAppResponse response = service.write(USER_ID, POST_ID, new CommentCreateAppRequest("  좋은 글이네요  ", null));

        InOrder order = inOrder(userReader, postRepository, communityGuard, commentRepository);
        order.verify(userReader).getMemberForUpdate(USER_ID);
        order.verify(postRepository).findByIdForUpdate(POST_ID);
        order.verify(communityGuard).requireNotSuspended(USER_ID);
        order.verify(commentRepository).save(any(Comment.class));

        Comment saved = savedComment();
        assertThat(saved.getPostId()).isEqualTo(POST_ID);
        assertThat(saved.getAuthorId()).isEqualTo(USER_ID);
        assertThat(saved.getParentId()).isNull();
        assertThat(saved.getContent()).isEqualTo("좋은 글이네요");

        assertThat(response.id()).isEqualTo(NEW_COMMENT_ID);
        assertThat(response.postId()).isEqualTo(POST_ID);
        assertThat(response.parentId()).isNull();
        assertThat(response.content()).isEqualTo("좋은 글이네요");
        assertThat(response.author().nickname()).isEqualTo("앨리스");
        assertThat(response.likeCount()).isZero();
        assertThat(response.liked()).isFalse();
        assertThat(response.replyCount()).isZero();
        assertThat(response.mine()).isTrue();
    }

    @Test
    void 내용이_비었거나_300자를_넘으면_아무것도_잠그지_않고_거부한다() {
        for (String content : new String[]{null, "", "   "}) {
            assertThatThrownBy(() -> service.write(USER_ID, POST_ID, new CommentCreateAppRequest(content, null)))
                    .isInstanceOf(MockBitException.class)
                    .extracting("errorCode").isEqualTo(MockbitErrorCode.COMMENT_CONTENT_EMPTY);
        }
        assertThatThrownBy(() -> service.write(USER_ID, POST_ID, new CommentCreateAppRequest("가".repeat(301), null)))
                .isInstanceOf(MockBitException.class)
                .extracting("errorCode").isEqualTo(MockbitErrorCode.COMMENT_CONTENT_TOO_LONG);

        verifyNoInteractions(userReader, postRepository, communityGuard, commentRepository);
    }

    @Test
    void 딱_300자인_댓글은_쓸_수_있다() {
        service.write(USER_ID, POST_ID, new CommentCreateAppRequest(" " + "가".repeat(300) + " ", null));

        assertThat(savedComment().getContent()).hasSize(300);
    }

    @Test
    void 없는_글에는_댓글을_달_수_없다() {
        when(postRepository.findByIdForUpdate(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.write(USER_ID, 99L, new CommentCreateAppRequest("댓글", null)))
                .isInstanceOf(MockBitException.class)
                .extracting("errorCode").isEqualTo(MockbitErrorCode.POST_NOT_FOUND);

        verify(commentRepository, never()).save(any());
    }

    @Test
    void 이용이_정지된_사용자는_댓글과_답글을_쓸_수_없다() {
        suspend(USER_ID);

        assertThatThrownBy(() -> service.write(USER_ID, POST_ID, new CommentCreateAppRequest("댓글", null)))
                .isInstanceOf(ForbiddenException.class)
                .hasMessage("커뮤니티 이용이 영구 정지되었습니다.")
                .extracting("errorCode").isEqualTo(MockbitErrorCode.COMMUNITY_SUSPENDED);
        assertThatThrownBy(() -> service.write(USER_ID, POST_ID, new CommentCreateAppRequest("답글", COMMENT_ID)))
                .isInstanceOf(ForbiddenException.class)
                .extracting("errorCode").isEqualTo(MockbitErrorCode.COMMUNITY_SUSPENDED);

        verify(commentRepository, never()).save(any());
    }

    @Test
    void 탈퇴한_사용자의_토큰으로는_글을_잠그기도_전에_거부한다() {
        when(userReader.getMemberForUpdate(USER_ID)).thenThrow(new AuthenticationException(MockbitErrorCode.ONLY_FOR_MEMBER));

        assertThatThrownBy(() -> service.write(USER_ID, POST_ID, new CommentCreateAppRequest("댓글", null)))
                .isInstanceOf(AuthenticationException.class);
        assertThatThrownBy(() -> service.like(USER_ID, COMMENT_ID)).isInstanceOf(AuthenticationException.class);
        assertThatThrownBy(() -> service.delete(USER_ID, REPLY_ID)).isInstanceOf(AuthenticationException.class);

        verifyNoInteractions(postRepository, commentRepository, commentLikeRepository);
    }

    @Test
    void 댓글에_답글을_달면_그_댓글이_부모가_된다() {
        CommentAppResponse response = service.write(USER_ID, POST_ID, new CommentCreateAppRequest("답글입니다", COMMENT_ID));

        assertThat(savedComment().getParentId()).isEqualTo(COMMENT_ID);
        assertThat(response.parentId()).isEqualTo(COMMENT_ID);
    }

    @Test
    void 답글에_답글을_달면_그_답글의_부모_댓글_밑에_나란히_달린다() {
        CommentAppResponse response = service.write(OTHER_ID, POST_ID, new CommentCreateAppRequest("답글의 답글", REPLY_ID));

        assertThat(savedComment().getParentId()).isEqualTo(COMMENT_ID);
        assertThat(response.parentId()).isEqualTo(COMMENT_ID);
    }

    @Test
    void 다른_글의_댓글이나_없는_댓글에는_답글을_달_수_없다() {
        when(commentRepository.findById(999L)).thenReturn(Optional.empty());

        // COMMENT_ID는 POST_ID에 달린 댓글이다.
        assertThatThrownBy(() -> service.write(USER_ID, OTHER_POST_ID, new CommentCreateAppRequest("답글", COMMENT_ID)))
                .isInstanceOf(MockBitException.class)
                .extracting("errorCode").isEqualTo(MockbitErrorCode.COMMENT_NOT_FOUND);
        assertThatThrownBy(() -> service.write(USER_ID, POST_ID, new CommentCreateAppRequest("답글", 999L)))
                .isInstanceOf(MockBitException.class)
                .extracting("errorCode").isEqualTo(MockbitErrorCode.COMMENT_NOT_FOUND);

        verify(commentRepository, never()).save(any());
    }

    /* 지우기 */

    @Test
    void 쓴_사람이_지우면_글을_잠근_뒤_답글과_좋아요를_함께_지운다() {
        service.delete(OTHER_ID, COMMENT_ID);

        InOrder order = inOrder(userReader, postRepository, commentLikeRepository, commentRepository);
        order.verify(userReader).getMemberForUpdate(OTHER_ID);
        order.verify(postRepository).findByIdForUpdate(POST_ID);
        order.verify(commentLikeRepository).deleteOfCommentWithReplies(COMMENT_ID);
        order.verify(commentRepository).deleteWithReplies(COMMENT_ID);
    }

    @Test
    void 남의_댓글은_지울_수_없다() {
        assertThatThrownBy(() -> service.delete(USER_ID, COMMENT_ID))
                .isInstanceOf(MockBitException.class)
                .hasMessage("댓글을 쓴 사람만 삭제할 수 있습니다.")
                .extracting("errorCode").isEqualTo(MockbitErrorCode.NOT_COMMENT_AUTHOR);

        verify(commentLikeRepository, never()).deleteOfCommentWithReplies(any());
        verify(commentRepository, never()).deleteWithReplies(any());
    }

    @Test
    void 글쓴이라도_자기_글에_달린_남의_댓글은_지울_수_없다() {
        // POST_ID의 글쓴이는 OTHER_ID이고 REPLY_ID는 USER_ID가 썼다.
        assertThatThrownBy(() -> service.delete(OTHER_ID, REPLY_ID))
                .extracting("errorCode").isEqualTo(MockbitErrorCode.NOT_COMMENT_AUTHOR);

        verify(commentRepository, never()).deleteWithReplies(any());
    }

    @Test
    void 없는_댓글과_글이_이미_지워진_댓글은_없다고_답한다() {
        when(commentRepository.findById(999L)).thenReturn(Optional.empty());
        when(postRepository.findByIdForUpdate(POST_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.delete(USER_ID, 999L))
                .extracting("errorCode").isEqualTo(MockbitErrorCode.COMMENT_NOT_FOUND);
        assertThatThrownBy(() -> service.delete(OTHER_ID, COMMENT_ID))
                .extracting("errorCode").isEqualTo(MockbitErrorCode.COMMENT_NOT_FOUND);

        verify(commentRepository, never()).deleteWithReplies(any());
    }

    @Test
    void 이용이_정지돼도_자기_댓글은_지울_수_있다() {
        suspend(USER_ID);

        service.delete(USER_ID, REPLY_ID);

        verify(commentRepository).deleteWithReplies(REPLY_ID);
        verifyNoInteractions(communityGuard);
    }

    @Test
    void 관리자는_남의_댓글도_글을_잠근_뒤_답글과_좋아요와_함께_지운다() {
        service.removeByAdmin(COMMENT_ID);

        InOrder order = inOrder(postRepository, commentLikeRepository, commentRepository);
        order.verify(postRepository).findByIdForUpdate(POST_ID);
        order.verify(commentLikeRepository).deleteOfCommentWithReplies(COMMENT_ID);
        order.verify(commentRepository).deleteWithReplies(COMMENT_ID);
        verifyNoInteractions(userReader);
    }

    @Test
    void 관리자가_지우려는_댓글이나_그_글이_이미_없으면_아무_일도_하지_않는다() {
        when(commentRepository.findById(999L)).thenReturn(Optional.empty());
        when(postRepository.findByIdForUpdate(POST_ID)).thenReturn(Optional.empty());

        service.removeByAdmin(999L);
        service.removeByAdmin(COMMENT_ID);

        verify(commentRepository, never()).deleteWithReplies(any());
        verifyNoInteractions(commentLikeRepository);
    }

    /* 좋아요 */

    @Test
    void 좋아요를_누르면_사용자와_글과_댓글을_차례로_잠그고_기록을_남긴다() {
        when(commentLikeRepository.countByCommentId(COMMENT_ID)).thenReturn(3L);

        LikeAppResponse response = service.like(USER_ID, COMMENT_ID);

        InOrder order = inOrder(userReader, postRepository, commentRepository, communityGuard, commentLikeRepository);
        order.verify(userReader).getMemberForUpdate(USER_ID);
        order.verify(postRepository).findByIdForUpdate(POST_ID);
        order.verify(commentRepository).findByIdForUpdate(COMMENT_ID);
        order.verify(communityGuard).requireNotSuspended(USER_ID);
        ArgumentCaptor<CommentLike> saved = ArgumentCaptor.forClass(CommentLike.class);
        order.verify(commentLikeRepository).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getCommentId()).isEqualTo(COMMENT_ID);
        assertThat(saved.getValue().getUserId()).isEqualTo(USER_ID);
        assertThat(saved.getValue().getCreatedAt()).isNotNull();
        assertThat(response).isEqualTo(new LikeAppResponse(true, 3));
    }

    @Test
    void 이미_누른_좋아요를_또_눌러도_기록은_하나이고_결과는_같다() {
        when(commentLikeRepository.existsByCommentIdAndUserId(COMMENT_ID, USER_ID)).thenReturn(true);
        when(commentLikeRepository.countByCommentId(COMMENT_ID)).thenReturn(3L);

        assertThat(service.like(USER_ID, COMMENT_ID)).isEqualTo(new LikeAppResponse(true, 3));
        assertThat(service.like(USER_ID, COMMENT_ID)).isEqualTo(new LikeAppResponse(true, 3));

        verify(commentLikeRepository, never()).saveAndFlush(any());
    }

    @Test
    void 자기_댓글에도_좋아요를_누를_수_있다() {
        when(commentLikeRepository.countByCommentId(REPLY_ID)).thenReturn(1L);

        assertThat(service.like(USER_ID, REPLY_ID)).isEqualTo(new LikeAppResponse(true, 1));
    }

    @Test
    void 이용이_정지된_사용자는_좋아요를_누를_수_없다() {
        suspend(USER_ID);

        assertThatThrownBy(() -> service.like(USER_ID, COMMENT_ID))
                .isInstanceOf(ForbiddenException.class)
                .extracting("errorCode").isEqualTo(MockbitErrorCode.COMMUNITY_SUSPENDED);

        verify(commentLikeRepository, never()).saveAndFlush(any());
    }

    @Test
    void 좋아요를_취소하면_기록을_지우고_하지_않은_좋아요를_취소해도_성공이다() {
        when(commentLikeRepository.deleteByCommentIdAndUserId(COMMENT_ID, USER_ID)).thenReturn(1, 0);
        when(commentLikeRepository.countByCommentId(COMMENT_ID)).thenReturn(2L);

        assertThat(service.unlike(USER_ID, COMMENT_ID)).isEqualTo(new LikeAppResponse(false, 2));
        assertThat(service.unlike(USER_ID, COMMENT_ID)).isEqualTo(new LikeAppResponse(false, 2));

        verify(commentLikeRepository, org.mockito.Mockito.times(2)).deleteByCommentIdAndUserId(COMMENT_ID, USER_ID);
    }

    @Test
    void 이용이_정지돼도_좋아요를_취소할_수는_있다() {
        suspend(USER_ID);

        assertThat(service.unlike(USER_ID, COMMENT_ID).liked()).isFalse();

        verify(commentLikeRepository).deleteByCommentIdAndUserId(COMMENT_ID, USER_ID);
        verifyNoInteractions(communityGuard);
    }

    @Test
    void 없는_댓글과_그사이_지워진_댓글에는_좋아요를_남기지_않는다() {
        when(commentRepository.findById(999L)).thenReturn(Optional.empty());
        // 글을 잠그고 다시 읽었더니 댓글이 지워져 있다.
        when(commentRepository.findByIdForUpdate(COMMENT_ID)).thenReturn(Optional.empty());
        // 댓글이 달린 글이 지워졌다.
        when(commentRepository.findById(300L)).thenReturn(Optional.of(comment(300, 77, OTHER_ID, null, "지워진 글의 댓글")));
        when(postRepository.findByIdForUpdate(77L)).thenReturn(Optional.empty());

        for (Long commentId : new Long[]{999L, COMMENT_ID, 300L}) {
            assertThatThrownBy(() -> service.like(USER_ID, commentId))
                    .isInstanceOf(MockBitException.class)
                    .extracting("errorCode").isEqualTo(MockbitErrorCode.COMMENT_NOT_FOUND);
            assertThatThrownBy(() -> service.unlike(USER_ID, commentId))
                    .extracting("errorCode").isEqualTo(MockbitErrorCode.COMMENT_NOT_FOUND);
        }

        verifyNoInteractions(commentLikeRepository);
    }

    /* 읽기 */

    @Test
    void 글의_댓글은_먼저_쓴_것부터_주고_하나_더_읽히면_다음_커서를_준다() {
        when(commentRepository.findTopLevel(POST_ID, 0L, PageRequest.of(0, 3))).thenReturn(List.of(
                comment(100, POST_ID, OTHER_ID, null, "첫 댓글"),
                comment(103, POST_ID, USER_ID, null, "둘째 댓글"),
                comment(107, POST_ID, OTHER_ID, null, "셋째 댓글")));
        when(commentLikeRepository.countByCommentIds(List.of(100L, 103L)))
                .thenReturn(List.<Object[]>of(new Object[]{100L, 5L}));
        when(commentRepository.countRepliesByParentIds(List.of(100L, 103L)))
                .thenReturn(List.<Object[]>of(new Object[]{103L, 2L}));
        when(commentLikeRepository.findLikedCommentIds(USER_ID, List.of(100L, 103L))).thenReturn(List.of(100L));

        CommentPageAppResponse response = service.getComments(USER_ID, POST_ID, PageQuery.first(2));

        assertThat(response.comments()).extracting(CommentAppResponse::id).containsExactly(100L, 103L);
        assertThat(response.comments()).extracting(CommentAppResponse::content).containsExactly("첫 댓글", "둘째 댓글");
        assertThat(response.comments()).extracting(comment -> comment.author().nickname()).containsExactly("바비", "앨리스");
        assertThat(response.comments()).extracting(CommentAppResponse::likeCount).containsExactly(5L, 0L);
        assertThat(response.comments()).extracting(CommentAppResponse::replyCount).containsExactly(0L, 2L);
        assertThat(response.comments()).extracting(CommentAppResponse::liked).containsExactly(true, false);
        assertThat(response.comments()).extracting(CommentAppResponse::mine).containsExactly(false, true);
        assertThat(response.comments().get(0).createdAt()).isEqualTo("2026-12-31T03:00:00Z");
        assertThat(response.nextCursor()).isEqualTo("103");
    }

    @Test
    void 커서를_주면_그_번호_다음_댓글부터_읽고_마지막_쪽이면_다음_커서가_없다() {
        when(commentRepository.findTopLevel(POST_ID, 103L, PageRequest.of(0, 21)))
                .thenReturn(List.of(comment(107, POST_ID, OTHER_ID, null, "셋째 댓글")));

        CommentPageAppResponse response = service.getComments(null, POST_ID, new PageQuery("103", 20));

        assertThat(response.comments()).extracting(CommentAppResponse::id).containsExactly(107L);
        assertThat(response.nextCursor()).isNull();
    }

    @Test
    void 로그아웃_상태로_읽으면_좋아요와_내_댓글_표시가_모두_꺼지고_좋아요_기록을_읽지_않는다() {
        when(commentRepository.findTopLevel(POST_ID, 0L, PageRequest.of(0, 21))).thenReturn(List.of(
                comment(100, POST_ID, OTHER_ID, null, "첫 댓글"), comment(103, POST_ID, USER_ID, null, "둘째 댓글")));
        when(commentLikeRepository.countByCommentIds(List.of(100L, 103L)))
                .thenReturn(List.<Object[]>of(new Object[]{100L, 5L}));

        CommentPageAppResponse response = service.getComments(null, POST_ID, PageQuery.first(20));

        assertThat(response.comments()).hasSize(2).allSatisfy(comment -> {
            assertThat(comment.liked()).isFalse();
            assertThat(comment.mine()).isFalse();
        });
        assertThat(response.comments().get(0).likeCount()).isEqualTo(5);
        verify(commentLikeRepository, never()).findLikedCommentIds(any(), any());
    }

    @Test
    void 없는_글의_댓글은_없는_글이라고_답하고_틀린_커서는_거부한다() {
        when(postRepository.existsById(99L)).thenReturn(false);

        assertThatThrownBy(() -> service.getComments(null, 99L, PageQuery.first(20)))
                .isInstanceOf(MockBitException.class)
                .extracting("errorCode").isEqualTo(MockbitErrorCode.POST_NOT_FOUND);
        assertThatThrownBy(() -> service.getComments(null, POST_ID, new PageQuery("abc", 20)))
                .extracting("errorCode").isEqualTo(MockbitErrorCode.INVALID_FEED_CONDITION);

        verify(commentRepository, never()).findTopLevel(any(), anyLong(), any());
    }

    @Test
    void 댓글의_답글은_먼저_쓴_것부터_주고_커서는_답글_번호다() {
        when(commentRepository.findReplies(COMMENT_ID, 0L, PageRequest.of(0, 2))).thenReturn(List.of(
                comment(101, POST_ID, USER_ID, COMMENT_ID, "첫 답글"), comment(104, POST_ID, OTHER_ID, COMMENT_ID, "둘째 답글")));
        when(commentRepository.findReplies(COMMENT_ID, 101L, PageRequest.of(0, 2)))
                .thenReturn(List.of(comment(104, POST_ID, OTHER_ID, COMMENT_ID, "둘째 답글")));

        CommentPageAppResponse first = service.getReplies(USER_ID, COMMENT_ID, PageQuery.first(1));
        CommentPageAppResponse second = service.getReplies(USER_ID, COMMENT_ID, new PageQuery(first.nextCursor(), 1));

        assertThat(first.comments()).extracting(CommentAppResponse::id).containsExactly(101L);
        assertThat(first.comments().get(0).parentId()).isEqualTo(COMMENT_ID);
        assertThat(first.comments().get(0).mine()).isTrue();
        assertThat(first.nextCursor()).isEqualTo("101");
        assertThat(second.comments()).extracting(CommentAppResponse::id).containsExactly(104L);
        assertThat(second.nextCursor()).isNull();
    }

    @Test
    void 없는_댓글의_답글은_없는_댓글이라고_답한다() {
        when(commentRepository.existsById(999L)).thenReturn(false);

        assertThatThrownBy(() -> service.getReplies(null, 999L, PageQuery.first(20)))
                .isInstanceOf(MockBitException.class)
                .extracting("errorCode").isEqualTo(MockbitErrorCode.COMMENT_NOT_FOUND);

        verify(commentRepository, never()).findReplies(any(), anyLong(), any());
    }
}
