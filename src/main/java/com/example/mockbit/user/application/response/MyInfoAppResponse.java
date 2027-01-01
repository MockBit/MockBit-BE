package com.example.mockbit.user.application.response;

import com.example.mockbit.user.application.ProfileImageUrl;
import com.example.mockbit.user.domain.User;

/**
 * 로그인한 사용자 본인의 정보.
 *
 * @param profileImageUrl 프로필 사진 주소. 사진이 없으면 null이고 화면은 기본 프로필을 그린다.
 * @param role            USER 또는 ADMIN. 화면은 ADMIN일 때만 관리자 메뉴를 보여 준다.
 */
public record MyInfoAppResponse(
        Long id,
        String userid,
        String nickname,
        String profileImageUrl,
        String role
) {
    public static MyInfoAppResponse of(User user) {
        return new MyInfoAppResponse(
                user.getId(),
                user.getUserid().getValue(),
                user.getNickname().getValue(),
                ProfileImageUrl.of(user),
                user.getRole().name()
        );
    }
}
