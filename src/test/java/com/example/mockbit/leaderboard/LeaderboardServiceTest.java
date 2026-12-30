package com.example.mockbit.leaderboard;

import com.example.mockbit.account.domain.Btc;
import com.example.mockbit.account.domain.repository.AccountRepository;
import com.example.mockbit.account.domain.repository.AccountRepository.UserBalance;
import com.example.mockbit.account.domain.repository.BtcRepository;
import com.example.mockbit.account.domain.repository.BtcRepository.UserBtc;
import com.example.mockbit.account.domain.repository.RealizedProfitRepository;
import com.example.mockbit.account.domain.repository.RealizedProfitRepository.UserProfitSummary;
import com.example.mockbit.leaderboard.application.LeaderboardPeriod;
import com.example.mockbit.leaderboard.application.LeaderboardService;
import com.example.mockbit.leaderboard.application.LeaderboardSort;
import com.example.mockbit.leaderboard.application.response.LeaderboardAppResponse;
import com.example.mockbit.leaderboard.application.response.LeaderboardEntryAppResponse;
import com.example.mockbit.order.domain.Order;
import com.example.mockbit.order.domain.repository.LimitOrderRepository;
import com.example.mockbit.user.domain.User;
import com.example.mockbit.user.domain.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyIterable;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class LeaderboardServiceTest {

    // 한국 시간 2026-12-30(수) 09:30
    private static final Instant NOW = Instant.parse("2026-12-30T00:30:00Z");

    private RealizedProfitRepository realizedProfitRepository;
    private LimitOrderRepository limitOrderRepository;
    private LeaderboardService leaderboardService;

    private final List<UserProfitSummary> summaries = new ArrayList<>();
    private final List<UserBalance> balances = new ArrayList<>();
    private final List<UserBtc> btcs = new ArrayList<>();
    private final List<User> users = new ArrayList<>();

    @BeforeEach
    void setUp() {
        realizedProfitRepository = mock(RealizedProfitRepository.class);
        AccountRepository accountRepository = mock(AccountRepository.class);
        BtcRepository btcRepository = mock(BtcRepository.class);
        UserRepository userRepository = mock(UserRepository.class);
        limitOrderRepository = mock(LimitOrderRepository.class);

        when(realizedProfitRepository.sumByUserSince(any(Instant.class))).thenReturn(summaries);
        when(accountRepository.findBalancesByUserIds(anyCollection())).thenReturn(balances);
        when(btcRepository.findAllByUserIds(anyCollection())).thenReturn(btcs);
        when(userRepository.findAllById(anyIterable())).thenReturn(users);
        when(limitOrderRepository.findByUserId(anyLong())).thenReturn(List.of());

        leaderboardService = new LeaderboardService(
                realizedProfitRepository, accountRepository, btcRepository, userRepository, limitOrderRepository,
                Clock.fixed(NOW, ZoneId.of("Asia/Seoul")));
    }

    /** 기간 실현 손익과 현재 원화 잔고를 가진 사용자를 등록한다. 포지션은 없다. */
    private void trader(long userId, String nickname, String profitAmount, long tradeCount, String balance) {
        User user = User.createUser("trader%04d".formatted(userId), "password1!", nickname);
        ReflectionTestUtils.setField(user, "id", userId);
        users.add(user);
        summaries.add(new UserProfitSummary() {
            public Long getUserId() { return userId; }
            public BigDecimal getProfitAmount() { return new BigDecimal(profitAmount); }
            public long getTradeCount() { return tradeCount; }
        });
        balances.add(new UserBalance() {
            public Long getUserId() { return userId; }
            public BigDecimal getBalance() { return new BigDecimal(balance); }
        });
    }

    private void holding(long userId, Btc btc) {
        btcs.add(new UserBtc() {
            public Long getUserId() { return userId; }
            public Btc getBtc() { return btc; }
        });
    }

    private void threeTraders() {
        trader(1L, "steady", "100000", 3, "10100000");  // 1,000만으로 +10만 → 1%
        trader(2L, "wiped", "-1000000", 1, "9000000");  // 1,000만으로 -100만 → -10%
        trader(3L, "small", "50000", 2, "550000");      // 50만으로 +5만 → 10%
    }

    @Test
    void 수익률_순위는_운용_자금_대비_실현_손익으로_매긴다() {
        threeTraders();

        LeaderboardAppResponse response = leaderboardService.getLeaderboard(
                LeaderboardPeriod.DAILY, LeaderboardSort.PROFIT_RATE, 50);

        assertThat(response.entries()).extracting(LeaderboardEntryAppResponse::nickname)
                .containsExactly("small", "steady", "wiped");
        assertThat(response.entries()).extracting(LeaderboardEntryAppResponse::profitRate)
                .containsExactly("10.00", "1.00", "-10.00");
        assertThat(response.entries()).extracting(LeaderboardEntryAppResponse::rank).containsExactly(1, 2, 3);
    }

    @Test
    void 수익_금액_순위는_실현_손익_합계로_매긴다() {
        threeTraders();

        LeaderboardAppResponse response = leaderboardService.getLeaderboard(
                LeaderboardPeriod.DAILY, LeaderboardSort.PROFIT_AMOUNT, 50);

        assertThat(response.entries()).extracting(LeaderboardEntryAppResponse::nickname)
                .containsExactly("steady", "small", "wiped");
        assertThat(response.entries()).extracting(LeaderboardEntryAppResponse::profitAmount)
                .containsExactly("100000", "50000", "-1000000");
        assertThat(response.entries().get(0).tradeCount()).isEqualTo(3);
        assertThat(response.entries().get(0).userId()).isEqualTo(1L);
    }

    @Test
    void 운용_자금에는_포지션_증거금과_미체결_매수_증거금이_포함된다() {
        trader(1L, "holder", "500000", 1, "8000000");
        Btc btc = new Btc(null);
        btc.increase("LONG", new BigDecimal("1000000"), new BigDecimal("100000000"), 10); // 증거금 100만
        holding(1L, btc);
        Order pendingBuy = Order.builder()
                .id("1").userId(1L).price("95000000").btcPrice("100000000").orderPrice("1000000")
                .leverage(10).position("LONG").sellOrBuy("BUY").build();
        Order pendingSell = Order.builder()
                .id("2").userId(1L).price("110000000").btcPrice("100000000").btcAmount("0.05")
                .position("LONG").sellOrBuy("SELL").build();
        when(limitOrderRepository.findByUserId(1L)).thenReturn(List.of(pendingBuy, pendingSell));

        LeaderboardAppResponse response = leaderboardService.getLeaderboard(
                LeaderboardPeriod.DAILY, LeaderboardSort.PROFIT_RATE, 50);

        // 현재 자산 800만 + 100만 + 100만 = 1,000만, 운용 자금 950만 → 50만 / 950만 = 5.26%
        assertThat(response.entries().get(0).profitRate()).isEqualTo("5.26");
    }

    @Test
    void 미체결_주문을_읽지_못해도_순위는_나온다() {
        trader(1L, "steady", "100000", 1, "10100000");
        when(limitOrderRepository.findByUserId(1L)).thenThrow(new IllegalStateException("redis down"));

        LeaderboardAppResponse response = leaderboardService.getLeaderboard(
                LeaderboardPeriod.DAILY, LeaderboardSort.PROFIT_RATE, 50);

        assertThat(response.entries()).hasSize(1);
        assertThat(response.entries().get(0).profitRate()).isEqualTo("1.00");
    }

    @Test
    void 기간_시작_시각_이후의_손익만_집계한다() {
        leaderboardService.getLeaderboard(LeaderboardPeriod.DAILY, LeaderboardSort.PROFIT_RATE, 50);
        leaderboardService.getLeaderboard(LeaderboardPeriod.WEEKLY, LeaderboardSort.PROFIT_RATE, 50);
        LeaderboardAppResponse monthly = leaderboardService.getLeaderboard(
                LeaderboardPeriod.MONTHLY, LeaderboardSort.PROFIT_AMOUNT, 50);

        verify(realizedProfitRepository).sumByUserSince(Instant.parse("2026-12-29T15:00:00Z")); // 12/30 0시(한국)
        verify(realizedProfitRepository).sumByUserSince(Instant.parse("2026-12-27T15:00:00Z")); // 12/28 월요일 0시
        verify(realizedProfitRepository).sumByUserSince(Instant.parse("2026-11-30T15:00:00Z")); // 12/1 0시
        assertThat(monthly.period()).isEqualTo("MONTHLY");
        assertThat(monthly.sort()).isEqualTo("PROFIT_AMOUNT");
        assertThat(monthly.startAt()).isEqualTo("2026-12-01T00:00:00+09:00");
        assertThat(monthly.entries()).isEmpty();
    }

    @Test
    void 요청한_수만큼만_돌려주고_범위를_벗어난_값은_보정한다() {
        threeTraders();

        assertThat(leaderboardService.getLeaderboard(LeaderboardPeriod.DAILY, LeaderboardSort.PROFIT_RATE, 2).entries())
                .extracting(LeaderboardEntryAppResponse::nickname).containsExactly("small", "steady");
        assertThat(leaderboardService.getLeaderboard(LeaderboardPeriod.DAILY, LeaderboardSort.PROFIT_RATE, 0).entries())
                .hasSize(1);
        assertThat(leaderboardService.getLeaderboard(LeaderboardPeriod.DAILY, LeaderboardSort.PROFIT_RATE, 1000).entries())
                .hasSize(3);
    }

    @Test
    void 탈퇴해서_사용자_정보가_없는_기록은_순위에서_뺀다() {
        threeTraders();
        users.removeIf(user -> user.getId().equals(2L));

        LeaderboardAppResponse response = leaderboardService.getLeaderboard(
                LeaderboardPeriod.DAILY, LeaderboardSort.PROFIT_RATE, 50);

        assertThat(response.entries()).extracting(LeaderboardEntryAppResponse::nickname)
                .containsExactly("small", "steady");
    }

    @Test
    void 운용_자금이_0_이하로_계산되면_수익률은_0으로_본다() {
        trader(1L, "odd", "100000", 1, "100000"); // 현재 자산 10만 - 손익 10만 = 0

        LeaderboardAppResponse response = leaderboardService.getLeaderboard(
                LeaderboardPeriod.DAILY, LeaderboardSort.PROFIT_RATE, 50);

        assertThat(response.entries().get(0).profitRate()).isEqualTo("0.00");
    }
}
