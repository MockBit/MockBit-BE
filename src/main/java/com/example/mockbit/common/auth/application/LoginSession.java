package com.example.mockbit.common.auth.application;

/**
 * 토큰에서 읽어 낸, 지금 살아 있는 로그인 세션.
 */
public record LoginSession(Long userId, String sessionId) {
}
