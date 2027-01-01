package com.example.mockbit.community.application.response;

/**
 * @param following     요청한 사람이 이 사용자를 팔로우하고 있는지
 * @param followerCount 이 사용자를 팔로우하는 사람 수
 */
public record FollowAppResponse(
        boolean following,
        long followerCount
) {
}
