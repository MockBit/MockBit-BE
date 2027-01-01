package com.example.mockbit.community.application.response;

import com.example.mockbit.user.application.ProfileImageUrl;
import com.example.mockbit.user.domain.User;

/**
 * 커뮤니티에서 보이는 한 사용자의 프로필.
 *
 * @param following 보는 사람이 이 사용자를 팔로우하고 있는지. 로그아웃 상태면 false
 * @param me        보는 사람 본인의 프로필인지
 */
public record CommunityProfileAppResponse(
        Long userId,
        String nickname,
        String profileImageUrl,
        long postCount,
        long followerCount,
        long followingCount,
        boolean following,
        boolean me
) {
    public static CommunityProfileAppResponse of(
            User user, long postCount, long followerCount, long followingCount, boolean following, boolean me
    ) {
        return new CommunityProfileAppResponse(
                user.getId(),
                user.getNickname().getValue(),
                ProfileImageUrl.of(user),
                postCount,
                followerCount,
                followingCount,
                following,
                me
        );
    }
}
