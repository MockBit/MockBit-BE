package com.example.mockbit.user.application.request;

import com.example.mockbit.user.domain.User;

/**
 * @param nickname     비워 보내면 자동으로 만든 닉네임으로 가입한다.
 * @param profileImage 고른 기본 프로필 사진의 이름. 비워 보내면 아무거나 하나를 준다.
 * @param profileColor 고른 배경 색상의 이름. 비워 보내면 그림마다 정해 둔 배경을 쓴다.
 */
public record UserJoinAppRequest(
        String userid,
        String password,
        String nickname,
        String profileImage,
        String profileColor
) {

    public User toUser() {
        return User.createUser(userid, password, nickname);
    }
}
