package com.example.mockbit.common.auth.application;

import java.util.Set;

/**
 * 로그아웃, 비밀번호 변경, 탈퇴 등으로 로그인 세션이 끊겼다. 그 세션으로 열어 둔 실시간 연결도 닫아야 한다.
 */
public record LoginSessionsExpiredEvent(Long userId, Set<String> sessionIds) {
}
