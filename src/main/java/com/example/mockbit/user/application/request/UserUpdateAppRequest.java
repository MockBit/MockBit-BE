package com.example.mockbit.user.application.request;

/**
 * 닉네임 변경 요청. 비밀번호는 현재 비밀번호를 확인하는 별도 요청(PasswordChangeAppRequest)으로만 바꾼다.
 */
public record UserUpdateAppRequest(
        String userid,
        String nickname
) {
    public boolean isNicknameExists() {
        return nickname != null && !nickname.isBlank();
    }
}
