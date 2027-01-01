package com.example.mockbit.order.application.response;

import java.util.List;

/**
 * 거래 통계. 금액은 소수점 없는 정수 문자열이다.
 *
 * @param days  한국 시간 기준 오늘을 포함한 최근 N일
 * @param daily 오래된 날짜부터 하루도 빠짐없이 N개
 */
public record TradeStatsAppResponse(int days, Summary summary, List<Daily> daily) {

    /**
     * @param winRate winCount / (winCount + lossCount) × 100. 손익이 0인 거래는 승패에서 뺀다.
     */
    public record Summary(
            String realizedProfit,
            int closedCount,
            int winCount,
            int lossCount,
            String winRate,
            String averageProfit,
            String bestProfit,
            String worstProfit,
            int liquidationCount
    ) {
    }

    public record Daily(String date, String realizedProfit, String cumulativeProfit, int closedCount) {
    }
}
