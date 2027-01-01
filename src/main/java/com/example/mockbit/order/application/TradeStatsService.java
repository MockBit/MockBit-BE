package com.example.mockbit.order.application;

import com.example.mockbit.account.domain.RealizedProfit;
import com.example.mockbit.account.domain.repository.RealizedProfitRepository;
import com.example.mockbit.common.config.TimeConfig;
import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.order.application.response.TradeStatsAppResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * 내 거래 통계. 매도·익절·손절·강제 청산으로 확정된 실현 손익만 집계한다.
 */
@Service
@RequiredArgsConstructor
public class TradeStatsService {

    public static final int DEFAULT_DAYS = 30;
    public static final int MAX_DAYS = 365;

    private final RealizedProfitRepository realizedProfitRepository;
    private final Clock clock;

    @Transactional(readOnly = true)
    public TradeStatsAppResponse getStats(Long userId, int days) {
        if (days < 1 || days > MAX_DAYS) {
            throw new MockBitException(MockbitErrorCode.INVALID_STATS_CONDITION);
        }
        LocalDate today = LocalDate.now(clock.withZone(TimeConfig.SERVICE_ZONE));
        LocalDate firstDay = today.minusDays(days - 1L);
        Instant from = firstDay.atStartOfDay(TimeConfig.SERVICE_ZONE).toInstant();

        List<RealizedProfit> profits =
                realizedProfitRepository.findByUserIdAndClosedAtGreaterThanEqualOrderByClosedAtAsc(userId, from);

        return new TradeStatsAppResponse(days, summaryOf(profits), dailyOf(profits, firstDay, today));
    }

    private TradeStatsAppResponse.Summary summaryOf(List<RealizedProfit> profits) {
        BigDecimal total = BigDecimal.ZERO;
        BigDecimal best = null;
        BigDecimal worst = null;
        int wins = 0;
        int losses = 0;
        int liquidations = 0;
        for (RealizedProfit profit : profits) {
            BigDecimal amount = profit.getProfitAmount();
            total = total.add(amount);
            best = best == null ? amount : best.max(amount);
            worst = worst == null ? amount : worst.min(amount);
            if (amount.signum() > 0) {
                wins++;
            } else if (amount.signum() < 0) {
                losses++;
            }
            if (RealizedProfit.LIQUIDATION.equals(profit.getReason())) {
                liquidations++;
            }
        }
        int decided = wins + losses;
        BigDecimal winRate = decided == 0
                ? BigDecimal.ZERO
                : BigDecimal.valueOf(wins).multiply(BigDecimal.valueOf(100)).divide(BigDecimal.valueOf(decided), 2, RoundingMode.HALF_UP);
        BigDecimal average = profits.isEmpty()
                ? BigDecimal.ZERO
                : total.divide(BigDecimal.valueOf(profits.size()), 0, RoundingMode.HALF_UP);

        return new TradeStatsAppResponse.Summary(
                whole(total),
                profits.size(),
                wins,
                losses,
                winRate.setScale(2, RoundingMode.HALF_UP).toPlainString(),
                whole(average),
                whole(best == null ? BigDecimal.ZERO : best),
                whole(worst == null ? BigDecimal.ZERO : worst),
                liquidations
        );
    }

    private List<TradeStatsAppResponse.Daily> dailyOf(List<RealizedProfit> profits, LocalDate firstDay, LocalDate today) {
        Map<LocalDate, BigDecimal> profitByDay = new TreeMap<>();
        Map<LocalDate, Integer> countByDay = new TreeMap<>();
        for (RealizedProfit profit : profits) {
            LocalDate day = profit.getClosedAt().atZone(TimeConfig.SERVICE_ZONE).toLocalDate();
            profitByDay.merge(day, profit.getProfitAmount(), BigDecimal::add);
            countByDay.merge(day, 1, Integer::sum);
        }

        List<TradeStatsAppResponse.Daily> daily = new ArrayList<>();
        BigDecimal cumulative = BigDecimal.ZERO;
        for (LocalDate day = firstDay; !day.isAfter(today); day = day.plusDays(1)) {
            BigDecimal dayProfit = profitByDay.getOrDefault(day, BigDecimal.ZERO);
            cumulative = cumulative.add(dayProfit);
            daily.add(new TradeStatsAppResponse.Daily(
                    day.toString(), whole(dayProfit), whole(cumulative), countByDay.getOrDefault(day, 0)));
        }
        return daily;
    }

    private String whole(BigDecimal value) {
        return value.setScale(0, RoundingMode.HALF_UP).toPlainString();
    }
}
