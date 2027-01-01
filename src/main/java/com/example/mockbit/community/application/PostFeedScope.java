package com.example.mockbit.community.application;

/**
 * 어떤 글을 목록에 담을지. 둘 다 null이면 모든 글이다.
 *
 * @param authorId   이 사용자가 쓴 글만
 * @param followerId 이 사용자가 팔로우한 사람의 글만
 */
public record PostFeedScope(Long authorId, Long followerId) {

    public static PostFeedScope everyone() {
        return new PostFeedScope(null, null);
    }

    public static PostFeedScope writtenBy(Long authorId) {
        return new PostFeedScope(authorId, null);
    }

    public static PostFeedScope followedBy(Long followerId) {
        return new PostFeedScope(null, followerId);
    }
}
