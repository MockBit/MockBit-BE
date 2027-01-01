package com.example.mockbit.stats.application;

import java.time.LocalDate;

/**
 * 날짜별 방문자 수(로그인한 상태로 서비스를 쓴 사용자 수, 중복 제거).
 */
public interface VisitStats {

    long visitorsOn(LocalDate date);

    /**
     * 두 날짜를 모두 포함한 기간에 한 번이라도 방문한 사용자 수
     */
    long visitorsBetween(LocalDate from, LocalDate to);
}
