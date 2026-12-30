package com.example.mockbit.leaderboard.application;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * 한 사용자의 기간 성과.
 *
 * @param profitAmount 기간 중 실현 손익 합계(원)
 * @param profitRate   기간 수익률(%)
 * @param tradeCount   기간 중 포지션을 닫은 횟수(매도 체결 + 강제 청산)
 */
public record LeaderboardEntry(
        Long userId,
        String nickname,
        BigDecimal profitAmount,
        BigDecimal profitRate,
        long tradeCount
) {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    /**
     * 수익률 = 실현 손익 / 운용 자금 × 100.
     * 운용 자금은 기간 시작 시점의 자산에 기간 중 충전액을 더한 값으로, 현재 자산에서 기간 실현 손익을 뺀 것과 같다.
     *
     * @param currentCapital 현재 자산(잔고 + 포지션 증거금 + 미체결 매수에 묶인 증거금). 미실현 손익은 넣지 않는다.
     */
    public static LeaderboardEntry of(Long userId, String nickname, BigDecimal profitAmount, long tradeCount, BigDecimal currentCapital) {
        BigDecimal baseCapital = currentCapital.subtract(profitAmount);
        BigDecimal profitRate = baseCapital.signum() > 0
                ? profitAmount.multiply(HUNDRED).divide(baseCapital, 8, RoundingMode.HALF_UP)
                : BigDecimal.ZERO;
        return new LeaderboardEntry(userId, nickname, profitAmount, profitRate, tradeCount);
    }
}
