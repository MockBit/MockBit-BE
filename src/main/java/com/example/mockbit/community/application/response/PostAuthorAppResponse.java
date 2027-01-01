package com.example.mockbit.community.application.response;

import com.example.mockbit.user.application.ProfileImageUrl;
import com.example.mockbit.user.domain.User;

/**
 * @param profileImageUrl 프로필 사진 주소. 없으면 null이고 화면은 기본 프로필을 그린다.
 */
public record PostAuthorAppResponse(
        Long userId,
        String nickname,
        String profileImageUrl
) {
    private static final String UNKNOWN_NICKNAME = "알 수 없음";

    public static PostAuthorAppResponse of(User user) {
        return new PostAuthorAppResponse(user.getId(), user.getNickname().getValue(), ProfileImageUrl.of(user));
    }

    public static PostAuthorAppResponse unknown(Long userId) {
        return new PostAuthorAppResponse(userId, UNKNOWN_NICKNAME, null);
    }
}
