package com.example.mockbit.common.auth.application;

/**
 * 로그인한 사용자가 서비스를 쓴 날을 적어 둔다. 이용 통계의 방문자 수에 쓴다.
 * 적지 못해도 요청은 그대로 처리돼야 하므로, 구현은 예외를 밖으로 던지지 않는다.
 */
public interface VisitRecorder {

    void recordVisit(Long userId);
}
