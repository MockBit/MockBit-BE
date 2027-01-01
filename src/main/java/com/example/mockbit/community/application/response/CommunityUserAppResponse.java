package com.example.mockbit.community.application.response;

import com.example.mockbit.user.application.ProfileImageUrl;
import com.example.mockbit.user.domain.User;

/**
 * 팔로워·팔로잉 목록의 한 사람.
 *
 * @param following 보는 사람이 이 사용자를 팔로우하고 있는지. 로그아웃 상태면 false
 * @param me        보는 사람 본인인지
 */
public record CommunityUserAppResponse(
        Long userId,
        String nickname,
        String profileImageUrl,
        boolean following,
        boolean me
) {
    public static CommunityUserAppResponse of(User user, boolean following, boolean me) {
        return new CommunityUserAppResponse(
                user.getId(), user.getNickname().getValue(), ProfileImageUrl.of(user), following, me);
    }
}
