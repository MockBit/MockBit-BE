package com.example.mockbit.community.application.response;

import com.example.mockbit.community.domain.Post;

/**
 * @param createdAt    쓴 시각(ISO-8601, UTC)
 * @param commentCount 댓글과 답글을 합친 수
 * @param liked     보는 사람이 좋아요를 눌렀는지. 로그아웃 상태면 false
 * @param reposted  보는 사람이 리포스트했는지. 로그아웃 상태면 false
 * @param mine      보는 사람이 쓴 글인지
 */
public record PostAppResponse(
        Long id,
        String content,
        String createdAt,
        PostAuthorAppResponse author,
        long likeCount,
        long repostCount,
        long commentCount,
        boolean liked,
        boolean reposted,
        boolean mine
) {
    public static PostAppResponse of(
            Post post, PostAuthorAppResponse author, long commentCount, boolean liked, boolean reposted, boolean mine
    ) {
        return new PostAppResponse(
                post.getId(),
                post.getContent(),
                post.getCreatedAt() == null ? null : post.getCreatedAt().toString(),
                author,
                post.getLikeCount(),
                post.getRepostCount(),
                commentCount,
                liked,
                reposted,
                mine
        );
    }
}
