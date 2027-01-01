package com.example.mockbit.community.application;

import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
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
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 댓글과 답글, 댓글 좋아요. 읽기는 누구나, 쓰기·지우기·좋아요는 로그인한 사용자만 할 수 있다.
 * <p>
 * 댓글을 남기거나 지우거나 좋아요를 누를 때는 사용자 행 다음에 그 글의 행을 잠근다.
 * 글이나 부모 댓글이 같은 순간에 지워져도 주인 없는 댓글·좋아요가 남지 않는다.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class CommentService {

    private final CommentRepository commentRepository;
    private final CommentLikeRepository commentLikeRepository;
    private final PostRepository postRepository;
    private final UserReader userReader;
    private final CommunityGuard communityGuard;
    private final CommentAssembler commentAssembler;

    /**
     * 글에 댓글을 달거나, parentId가 있으면 그 댓글에 답글을 단다.
     * 답글은 한 단계만 있다. 답글에 답글을 달면 같은 부모 댓글 밑에 나란히 달린다.
     */
    @Transactional
    public CommentAppResponse write(Long userId, Long postId, CommentCreateAppRequest request) {
        String content = Comment.validated(request.content());
        userReader.getMemberForUpdate(userId);
        lockPost(postId, MockbitErrorCode.POST_NOT_FOUND);
        communityGuard.requireNotSuspended(userId);

        Long parentId = request.parentId() == null ? null : topLevelParentOf(postId, request.parentId());
        Comment comment = commentRepository.save(new Comment(postId, userId, parentId, content));
        return commentAssembler.assemble(comment, userId);
    }

    /**
     * 쓴 사람만 지울 수 있다. 댓글에 달린 답글과 좋아요도 함께 지운다.
     */
    @Transactional
    public void delete(Long userId, Long commentId) {
        userReader.getMemberForUpdate(userId);
        Comment comment = commentRepository.findById(commentId)
                .orElseThrow(() -> new MockBitException(MockbitErrorCode.COMMENT_NOT_FOUND));
        if (!comment.isWrittenBy(userId)) {
            throw new MockBitException(MockbitErrorCode.NOT_COMMENT_AUTHOR);
        }
        lockPost(comment.getPostId(), MockbitErrorCode.COMMENT_NOT_FOUND);
        remove(commentId);
        log.info("댓글을 지웠습니다. - User: {}, Comment: {}", userId, commentId);
    }

    /**
     * 관리자가 신고된 댓글을 지운다. 이미 없으면 아무 일도 하지 않는다.
     */
    @Transactional
    public void removeByAdmin(Long commentId) {
        commentRepository.findById(commentId).ifPresent(comment -> {
            if (postRepository.findByIdForUpdate(comment.getPostId()).isPresent()) {
                remove(commentId);
            }
        });
    }

    @Transactional
    public LikeAppResponse like(Long userId, Long commentId) {
        userReader.getMemberForUpdate(userId);
        lockComment(commentId);
        communityGuard.requireNotSuspended(userId);
        if (!commentLikeRepository.existsByCommentIdAndUserId(commentId, userId)) {
            commentLikeRepository.saveAndFlush(new CommentLike(commentId, userId));
        }
        return new LikeAppResponse(true, commentLikeRepository.countByCommentId(commentId));
    }

    @Transactional
    public LikeAppResponse unlike(Long userId, Long commentId) {
        userReader.getMemberForUpdate(userId);
        lockComment(commentId);
        commentLikeRepository.deleteByCommentIdAndUserId(commentId, userId);
        return new LikeAppResponse(false, commentLikeRepository.countByCommentId(commentId));
    }

    /**
     * 글에 바로 달린 댓글. 먼저 쓴 것부터 보여 준다.
     *
     * @param viewerId 보는 사람. 로그아웃 상태면 null
     */
    @Transactional(readOnly = true)
    public CommentPageAppResponse getComments(Long viewerId, Long postId, PageQuery query) {
        if (!postRepository.existsById(postId)) {
            throw new MockBitException(MockbitErrorCode.POST_NOT_FOUND);
        }
        return toPage(CursorPage.of(
                commentRepository.findTopLevel(postId, query.afterId(), query.limitWithLookahead()),
                query.size(), Comment::getId), viewerId);
    }

    /**
     * 한 댓글에 달린 답글. 먼저 쓴 것부터 보여 준다.
     */
    @Transactional(readOnly = true)
    public CommentPageAppResponse getReplies(Long viewerId, Long commentId, PageQuery query) {
        if (!commentRepository.existsById(commentId)) {
            throw new MockBitException(MockbitErrorCode.COMMENT_NOT_FOUND);
        }
        return toPage(CursorPage.of(
                commentRepository.findReplies(commentId, query.afterId(), query.limitWithLookahead()),
                query.size(), Comment::getId), viewerId);
    }

    private CommentPageAppResponse toPage(CursorPage<Comment> page, Long viewerId) {
        return new CommentPageAppResponse(commentAssembler.assemble(page.items(), viewerId), page.nextCursor());
    }

    /**
     * 답글이 달릴 부모 댓글의 번호. 같은 글의 댓글이어야 하고, 답글을 가리키면 그 답글의 부모로 올린다.
     */
    private Long topLevelParentOf(Long postId, Long parentId) {
        Comment parent = commentRepository.findById(parentId)
                .filter(comment -> comment.getPostId().equals(postId))
                .orElseThrow(() -> new MockBitException(MockbitErrorCode.COMMENT_NOT_FOUND));
        return parent.isReply() ? parent.getParentId() : parent.getId();
    }

    private void lockPost(Long postId, MockbitErrorCode whenMissing) {
        postRepository.findByIdForUpdate(postId).orElseThrow(() -> new MockBitException(whenMissing));
    }

    /**
     * 댓글이 달린 글의 행을 잠근 뒤, 댓글이 아직 있는지 최신 값으로 다시 확인한다.
     */
    private void lockComment(Long commentId) {
        Comment comment = commentRepository.findById(commentId)
                .orElseThrow(() -> new MockBitException(MockbitErrorCode.COMMENT_NOT_FOUND));
        lockPost(comment.getPostId(), MockbitErrorCode.COMMENT_NOT_FOUND);
        commentRepository.findByIdForUpdate(commentId)
                .orElseThrow(() -> new MockBitException(MockbitErrorCode.COMMENT_NOT_FOUND));
    }

    private void remove(Long commentId) {
        commentLikeRepository.deleteOfCommentWithReplies(commentId);
        commentRepository.deleteWithReplies(commentId);
    }
}
