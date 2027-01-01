package com.example.mockbit.community.application.request;

/**
 * @param parentId 답글이면 부모 댓글의 번호. 글에 바로 다는 댓글이면 null
 */
public record CommentCreateAppRequest(
        String content,
        Long parentId
) {
}
