package com.example.mockbit.user.application.request;

/**
 * 회원 탈퇴 요청. 되돌릴 수 없는 일이라 비밀번호를 다시 확인한다.
 */
public record UserWithdrawAppRequest(
        String password
) {
}
