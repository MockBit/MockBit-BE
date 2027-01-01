package com.example.mockbit.order;

import com.example.mockbit.account.domain.ClosedPosition;
import com.example.mockbit.account.domain.RealizedProfit;
import com.example.mockbit.account.domain.repository.RealizedProfitRepository;
import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.market.domain.Market;
import com.example.mockbit.order.application.TradeStatsService;
import com.example.mockbit.order.application.response.TradeStatsAppResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class TradeStatsServiceTest {

    private static final Long USER_ID = 1L;
    /** 한국 시간 2026-12-31 09:30 */
    private static final Instant NOW = Instant.parse("2026-12-31T00:30:00Z");

    private RealizedProfitRepository realizedProfitRepository;
    private TradeStatsService tradeStatsService;

    @BeforeEach
    void setUp() {
        realizedProfitRepository = mock(RealizedProfitRepository.class);
        tradeStatsService = new TradeStatsService(realizedProfitRepository, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    /** 증거금 100만 원짜리 포지션을 닫아 profit만큼 벌거나 잃은 기록 */
    private RealizedProfit sell(String profit, String closedAt) {
        BigDecimal settlement = new BigDecimal("1000000").add(new BigDecimal(profit));
        return RealizedProfit.ofSell(USER_ID,
                new ClosedPosition(Market.BTC, "LONG", new BigDecimal("0.1"), new BigDecimal("1000000"), settlement),
                Instant.parse(closedAt));
    }

    private RealizedProfit liquidation(String closedAt) {
        return RealizedProfit.ofLiquidation(USER_ID,
                new ClosedPosition(Market.BTC, "LONG", new BigDecimal("0.1"), new BigDecimal("1000000"), BigDecimal.ZERO),
                Instant.parse(closedAt));
    }

    private void given(RealizedProfit... profits) {
        when(realizedProfitRepository.findByUserIdAndClosedAtGreaterThanEqualOrderByClosedAtAsc(eq(USER_ID), any()))
                .thenReturn(List.of(profits));
    }

    @Test
    void 한국_시간으로_오늘을_포함한_최근_N일을_조회한다() {
        given();

        tradeStatsService.getStats(USER_ID, 7);

        // 2026-12-25 00:00 KST
        verify(realizedProfitRepository).findByUserIdAndClosedAtGreaterThanEqualOrderByClosedAtAsc(
                USER_ID, Instant.parse("2026-12-24T15:00:00Z"));
    }

    @Test
    void 거래가_없으면_모두_0이고_날짜는_빠짐없이_채운다() {
        given();

        TradeStatsAppResponse stats = tradeStatsService.getStats(USER_ID, 3);

        assertThat(stats.days()).isEqualTo(3);
        assertThat(stats.summary().realizedProfit()).isEqualTo("0");
        assertThat(stats.summary().closedCount()).isZero();
        assertThat(stats.summary().winRate()).isEqualTo("0.00");
        assertThat(stats.summary().averageProfit()).isEqualTo("0");
        assertThat(stats.summary().bestProfit()).isEqualTo("0");
        assertThat(stats.summary().worstProfit()).isEqualTo("0");
        assertThat(stats.daily()).extracting(TradeStatsAppResponse.Daily::date)
                .containsExactly("2026-12-29", "2026-12-30", "2026-12-31");
        assertThat(stats.daily()).allSatisfy(day -> {
            assertThat(day.realizedProfit()).isEqualTo("0");
            assertThat(day.cumulativeProfit()).isEqualTo("0");
            assertThat(day.closedCount()).isZero();
        });
    }

    @Test
    void 손익_합계_승률_평균_최고_최저를_계산한다() {
        given(
                sell("500000", "2026-12-29T03:00:00Z"),
                sell("-200000", "2026-12-30T03:00:00Z"),
                sell("0", "2026-12-30T04:00:00Z"),      // 본전은 승패에서 뺀다
                sell("300000", "2026-12-30T05:00:00Z"),
                liquidation("2026-12-30T16:00:00Z")     // 한국 시간으로는 12월 31일 01:00
        );

        TradeStatsAppResponse.Summary summary = tradeStatsService.getStats(USER_ID, 3).summary();

        assertThat(summary.realizedProfit()).isEqualTo("-400000");
        assertThat(summary.closedCount()).isEqualTo(5);
        assertThat(summary.winCount()).isEqualTo(2);
        assertThat(summary.lossCount()).isEqualTo(2);
        assertThat(summary.winRate()).isEqualTo("50.00");
        assertThat(summary.averageProfit()).isEqualTo("-80000");
        assertThat(summary.bestProfit()).isEqualTo("500000");
        assertThat(summary.worstProfit()).isEqualTo("-1000000");
        assertThat(summary.liquidationCount()).isEqualTo(1);
    }

    @Test
    void 날짜별_손익과_누적_손익은_한국_날짜_기준이다() {
        given(
                sell("500000", "2026-12-29T03:00:00Z"),
                sell("-200000", "2026-12-30T03:00:00Z"),
                sell("300000", "2026-12-30T05:00:00Z"),
                liquidation("2026-12-30T16:00:00Z")
        );

        List<TradeStatsAppResponse.Daily> daily = tradeStatsService.getStats(USER_ID, 3).daily();

        assertThat(daily).containsExactly(
                new TradeStatsAppResponse.Daily("2026-12-29", "500000", "500000", 1),
                new TradeStatsAppResponse.Daily("2026-12-30", "100000", "600000", 2),
                new TradeStatsAppResponse.Daily("2026-12-31", "-1000000", "-400000", 1)
        );
    }

    @Test
    void 승률은_소수_둘째_자리까지_반올림한다() {
        given(
                sell("100", "2026-12-31T00:00:00Z"),
                sell("100", "2026-12-31T00:01:00Z"),
                sell("-100", "2026-12-31T00:02:00Z")
        );

        assertThat(tradeStatsService.getStats(USER_ID, 1).summary().winRate()).isEqualTo("66.67");
    }

    @Test
    void 기간은_1일부터_365일까지만_받는다() {
        given();

        tradeStatsService.getStats(USER_ID, 1);
        assertThat(tradeStatsService.getStats(USER_ID, 365).daily()).hasSize(365);

        for (int days : new int[]{0, -1, 366}) {
            assertThatThrownBy(() -> tradeStatsService.getStats(USER_ID, days))
                    .isInstanceOf(MockBitException.class)
                    .extracting("errorCode").isEqualTo(MockbitErrorCode.INVALID_STATS_CONDITION);
        }
    }

    @Test
    void 잘못된_기간이면_조회하지_않는다() {
        assertThatThrownBy(() -> tradeStatsService.getStats(USER_ID, 0)).isInstanceOf(MockBitException.class);

        verifyNoInteractions(realizedProfitRepository);
    }
}
