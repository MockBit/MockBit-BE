package com.example.mockbit.leaderboard;

import com.example.mockbit.account.domain.Position;
import com.example.mockbit.account.domain.repository.AccountRepository.UserBalance;
import com.example.mockbit.account.domain.repository.AccountRepository;
import com.example.mockbit.account.domain.repository.PositionRepository.UserPosition;
import com.example.mockbit.account.domain.repository.PositionRepository;
import com.example.mockbit.account.domain.repository.RealizedProfitRepository.UserProfitSummary;
import com.example.mockbit.account.domain.repository.RealizedProfitRepository;
import com.example.mockbit.leaderboard.application.LeaderboardPeriod;
import com.example.mockbit.leaderboard.application.LeaderboardService;
import com.example.mockbit.leaderboard.application.LeaderboardSort;
import com.example.mockbit.leaderboard.application.response.LeaderboardAppResponse;
import com.example.mockbit.leaderboard.application.response.LeaderboardEntryAppResponse;
import com.example.mockbit.market.domain.Market;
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
    private UserRepository userRepository;
    private LeaderboardService leaderboardService;

    private final List<UserProfitSummary> summaries = new ArrayList<>();
    private final List<UserBalance> balances = new ArrayList<>();
    private final List<UserPosition> btcs = new ArrayList<>();
    private final List<User> users = new ArrayList<>();

    @BeforeEach
    void setUp() {
        realizedProfitRepository = mock(RealizedProfitRepository.class);
        AccountRepository accountRepository = mock(AccountRepository.class);
        PositionRepository positionRepository = mock(PositionRepository.class);
        userRepository = mock(UserRepository.class);
        limitOrderRepository = mock(LimitOrderRepository.class);

        when(realizedProfitRepository.sumByUserSince(any(Instant.class))).thenReturn(summaries);
        when(accountRepository.findBalancesByUserIds(anyCollection())).thenReturn(balances);
        when(positionRepository.findAllByUserIds(anyCollection())).thenReturn(btcs);
        when(userRepository.findAllById(anyIterable())).thenReturn(users);
        when(limitOrderRepository.findByUserId(anyLong())).thenReturn(List.of());

        leaderboardService = new LeaderboardService(
                realizedProfitRepository, accountRepository, positionRepository, userRepository, limitOrderRepository,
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

    private void holding(long userId, Position btc) {
        btcs.add(new UserPosition() {
            public Long getUserId() { return userId; }
            public Position getPosition() { return btc; }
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
                LeaderboardPeriod.DAILY, LeaderboardSort.PROFIT_RATE, 50, null);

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
                LeaderboardPeriod.DAILY, LeaderboardSort.PROFIT_AMOUNT, 50, null);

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
        Position btc = new Position(null, Market.BTC);
        btc.increase("LONG", new BigDecimal("1000000"), new BigDecimal("100000000"), 10); // 증거금 100만
        holding(1L, btc);
        Order pendingBuy = Order.builder()
                .id("1").userId(1L).price("95000000").marketPrice("100000000").orderPrice("1000000")
                .leverage(10).position("LONG").sellOrBuy("BUY").build();
        Order pendingSell = Order.builder()
                .id("2").userId(1L).price("110000000").marketPrice("100000000").quantity("0.05")
                .position("LONG").sellOrBuy("SELL").build();
        when(limitOrderRepository.findByUserId(1L)).thenReturn(List.of(pendingBuy, pendingSell));

        LeaderboardAppResponse response = leaderboardService.getLeaderboard(
                LeaderboardPeriod.DAILY, LeaderboardSort.PROFIT_RATE, 50, null);

        // 현재 자산 800만 + 100만 + 100만 = 1,000만, 운용 자금 950만 → 50만 / 950만 = 5.26%
        assertThat(response.entries().get(0).profitRate()).isEqualTo("5.26");
    }

    @Test
    void 미체결_주문을_읽지_못해도_순위는_나온다() {
        trader(1L, "steady", "100000", 1, "10100000");
        when(limitOrderRepository.findByUserId(1L)).thenThrow(new IllegalStateException("redis down"));

        LeaderboardAppResponse response = leaderboardService.getLeaderboard(
                LeaderboardPeriod.DAILY, LeaderboardSort.PROFIT_RATE, 50, null);

        assertThat(response.entries()).hasSize(1);
        assertThat(response.entries().get(0).profitRate()).isEqualTo("1.00");
    }

    @Test
    void 기간_시작_시각_이후의_손익만_집계한다() {
        leaderboardService.getLeaderboard(LeaderboardPeriod.DAILY, LeaderboardSort.PROFIT_RATE, 50, null);
        leaderboardService.getLeaderboard(LeaderboardPeriod.WEEKLY, LeaderboardSort.PROFIT_RATE, 50, null);
        LeaderboardAppResponse monthly = leaderboardService.getLeaderboard(
                LeaderboardPeriod.MONTHLY, LeaderboardSort.PROFIT_AMOUNT, 50, null);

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

        assertThat(leaderboardService.getLeaderboard(LeaderboardPeriod.DAILY, LeaderboardSort.PROFIT_RATE, 2, null).entries())
                .extracting(LeaderboardEntryAppResponse::nickname).containsExactly("small", "steady");
        assertThat(leaderboardService.getLeaderboard(LeaderboardPeriod.DAILY, LeaderboardSort.PROFIT_RATE, 0, null).entries())
                .hasSize(1);
        assertThat(leaderboardService.getLeaderboard(LeaderboardPeriod.DAILY, LeaderboardSort.PROFIT_RATE, 1000, null).entries())
                .hasSize(3);
    }

    @Test
    void 탈퇴해서_사용자_정보가_없는_기록은_순위에서_뺀다() {
        threeTraders();
        users.removeIf(user -> user.getId().equals(2L));

        LeaderboardAppResponse response = leaderboardService.getLeaderboard(
                LeaderboardPeriod.DAILY, LeaderboardSort.PROFIT_RATE, 50, null);

        assertThat(response.entries()).extracting(LeaderboardEntryAppResponse::nickname)
                .containsExactly("small", "steady");
    }

    @Test
    void 운용_자금이_0_이하로_계산되면_수익률은_0으로_본다() {
        trader(1L, "odd", "100000", 1, "100000"); // 현재 자산 10만 - 손익 10만 = 0

        LeaderboardAppResponse response = leaderboardService.getLeaderboard(
                LeaderboardPeriod.DAILY, LeaderboardSort.PROFIT_RATE, 50, null);

        assertThat(response.entries().get(0).profitRate()).isEqualTo("0.00");
    }

    @Test
    void 로그아웃_상태면_내_순위를_담지_않는다() {
        threeTraders();

        LeaderboardAppResponse response = leaderboardService.getLeaderboard(
                LeaderboardPeriod.DAILY, LeaderboardSort.PROFIT_RATE, 50, null);

        assertThat(response.me()).isNull();
        assertThat(response.totalCount()).isEqualTo(3);
    }

    @Test
    void 내_순위는_보여_주는_개수_밖이어도_전체에서의_순위다() {
        threeTraders();

        LeaderboardAppResponse response = leaderboardService.getLeaderboard(
                LeaderboardPeriod.DAILY, LeaderboardSort.PROFIT_RATE, 1, 2L);

        assertThat(response.entries()).extracting(LeaderboardEntryAppResponse::nickname).containsExactly("small");
        assertThat(response.totalCount()).isEqualTo(3);
        assertThat(response.me().rank()).isEqualTo(3);
        assertThat(response.me().userId()).isEqualTo(2L);
        assertThat(response.me().nickname()).isEqualTo("wiped");
        assertThat(response.me().profitAmount()).isEqualTo("-1000000");
        assertThat(response.me().profitRate()).isEqualTo("-10.00");
        assertThat(response.me().tradeCount()).isEqualTo(1);
    }

    @Test
    void 내_순위는_정렬_기준을_따른다() {
        threeTraders();

        assertThat(leaderboardService.getLeaderboard(LeaderboardPeriod.DAILY, LeaderboardSort.PROFIT_RATE, 50, 1L).me().rank())
                .isEqualTo(2);
        assertThat(leaderboardService.getLeaderboard(LeaderboardPeriod.DAILY, LeaderboardSort.PROFIT_AMOUNT, 50, 1L).me().rank())
                .isEqualTo(1);
    }

    @Test
    void 이_기간에_닫은_포지션이_없으면_순위_없이_내_정보만_담는다() {
        threeTraders();
        User newcomer = User.createUser("newcomer1", "password1!", "새내기");
        ReflectionTestUtils.setField(newcomer, "id", 9L);
        newcomer.changeProfileImage("0123456789abcdef0123456789abcdef.jpg");
        when(userRepository.findById(9L)).thenReturn(java.util.Optional.of(newcomer));

        LeaderboardAppResponse response = leaderboardService.getLeaderboard(
                LeaderboardPeriod.DAILY, LeaderboardSort.PROFIT_RATE, 50, 9L);

        assertThat(response.me().rank()).isNull();
        assertThat(response.me().nickname()).isEqualTo("새내기");
        assertThat(response.me().profileImageUrl()).isEqualTo("/api/profile-images/0123456789abcdef0123456789abcdef.jpg");
        assertThat(response.me().profitAmount()).isEqualTo("0");
        assertThat(response.me().profitRate()).isEqualTo("0.00");
        assertThat(response.me().tradeCount()).isZero();
        assertThat(response.entries()).hasSize(3);
    }

    @Test
    void 탈퇴한_사용자의_토큰이면_내_순위를_담지_않는다() {
        threeTraders();
        when(userRepository.findById(99L)).thenReturn(java.util.Optional.empty());

        assertThat(leaderboardService.getLeaderboard(LeaderboardPeriod.DAILY, LeaderboardSort.PROFIT_RATE, 50, 99L).me())
                .isNull();
    }

    @Test
    void 순위에_프로필_사진_주소를_담고_사진이_없으면_비운다() {
        threeTraders();
        users.get(0).changeProfileImage("0123456789abcdef0123456789abcdef.png");

        LeaderboardAppResponse response = leaderboardService.getLeaderboard(
                LeaderboardPeriod.DAILY, LeaderboardSort.PROFIT_AMOUNT, 50, 1L);

        assertThat(response.entries().get(0).profileImageUrl())
                .isEqualTo("/api/profile-images/0123456789abcdef0123456789abcdef.png");
        assertThat(response.entries().get(1).profileImageUrl()).isNull();
        assertThat(response.me().profileImageUrl()).isEqualTo("/api/profile-images/0123456789abcdef0123456789abcdef.png");
    }
}
