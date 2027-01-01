package com.example.mockbit.community.application.response;

import com.example.mockbit.community.domain.Comment;

/**
 * @param parentId   답글이면 부모 댓글의 번호. 글에 바로 단 댓글이면 null
 * @param createdAt  쓴 시각(ISO-8601, UTC)
 * @param liked      보는 사람이 좋아요를 눌렀는지. 로그아웃 상태면 false
 * @param replyCount 이 댓글에 달린 답글 수. 답글이면 0
 * @param mine       보는 사람이 쓴 댓글인지
 */
public record CommentAppResponse(
        Long id,
        Long postId,
        Long parentId,
        String content,
        String createdAt,
        PostAuthorAppResponse author,
        long likeCount,
        boolean liked,
        long replyCount,
        boolean mine
) {
    public static CommentAppResponse of(
            Comment comment, PostAuthorAppResponse author, long likeCount, boolean liked, long replyCount, boolean mine
    ) {
        return new CommentAppResponse(
                comment.getId(),
                comment.getPostId(),
                comment.getParentId(),
                comment.getContent(),
                comment.getCreatedAt() == null ? null : comment.getCreatedAt().toString(),
                author,
                likeCount,
                liked,
                replyCount,
                mine
        );
    }
}
