package com.example.mockbit.common.auth.application;

/**
 * 로그인한 사용자가 관리자인지 알려 준다. 관리자 전용 주소를 지키는 데 쓴다.
 */
public interface AdminChecker {

    boolean isAdmin(Long userId);
}
