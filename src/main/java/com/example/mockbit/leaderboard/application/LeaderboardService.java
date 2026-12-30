package com.example.mockbit.leaderboard.application;

import com.example.mockbit.account.domain.repository.AccountRepository;
import com.example.mockbit.account.domain.repository.BtcRepository;
import com.example.mockbit.account.domain.repository.RealizedProfitRepository;
import com.example.mockbit.account.domain.repository.RealizedProfitRepository.UserProfitSummary;
import com.example.mockbit.leaderboard.application.response.LeaderboardAppResponse;
import com.example.mockbit.leaderboard.application.response.LeaderboardEntryAppResponse;
import com.example.mockbit.order.domain.Order;
import com.example.mockbit.order.domain.repository.LimitOrderRepository;
import com.example.mockbit.user.domain.User;
import com.example.mockbit.user.domain.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 기간별 실현 손익 순위. 기간 안에 포지션을 한 번이라도 닫은 사용자만 순위에 오른다.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class LeaderboardService {

    public static final int DEFAULT_LIMIT = 50;
    public static final int MAX_LIMIT = 100;

    private final RealizedProfitRepository realizedProfitRepository;
    private final AccountRepository accountRepository;
    private final BtcRepository btcRepository;
    private final UserRepository userRepository;
    private final LimitOrderRepository limitOrderRepository;
    private final Clock clock;

    @Transactional(readOnly = true)
    public LeaderboardAppResponse getLeaderboard(LeaderboardPeriod period, LeaderboardSort sort, int limit) {
        ZonedDateTime startAt = period.startOf(ZonedDateTime.now(clock));
        List<UserProfitSummary> summaries = realizedProfitRepository.sumByUserSince(startAt.toInstant());

        Set<Long> userIds = summaries.stream().map(UserProfitSummary::getUserId).collect(Collectors.toSet());
        Map<Long, String> nicknames = nicknamesOf(userIds);
        Map<Long, BigDecimal> capitals = currentCapitalsOf(userIds);

        List<LeaderboardEntry> ranked = summaries.stream()
                .filter(summary -> nicknames.containsKey(summary.getUserId()))
                .map(summary -> LeaderboardEntry.of(
                        summary.getUserId(),
                        nicknames.get(summary.getUserId()),
                        summary.getProfitAmount(),
                        summary.getTradeCount(),
                        capitals.getOrDefault(summary.getUserId(), BigDecimal.ZERO)))
                .sorted(sort.comparator())
                .limit(Math.min(Math.max(limit, 1), MAX_LIMIT))
                .toList();

        List<LeaderboardEntryAppResponse> entries = new ArrayList<>();
        for (int i = 0; i < ranked.size(); i++) {
            entries.add(LeaderboardEntryAppResponse.of(i + 1, ranked.get(i)));
        }
        return new LeaderboardAppResponse(
                period.name(),
                sort.name(),
                DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(startAt),
                entries
        );
    }

    private Map<Long, String> nicknamesOf(Set<Long> userIds) {
        if (userIds.isEmpty()) {
            return Map.of();
        }
        return userRepository.findAllById(userIds).stream()
                .collect(Collectors.toMap(User::getId, user -> user.getNickname().getValue()));
    }

    /**
     * 사용자별 현재 자산 = 원화 잔고 + 보유 포지션 증거금 + 미체결 지정가 매수에 묶인 증거금.
     */
    private Map<Long, BigDecimal> currentCapitalsOf(Set<Long> userIds) {
        Map<Long, BigDecimal> capitals = new HashMap<>();
        if (userIds.isEmpty()) {
            return capitals;
        }
        accountRepository.findBalancesByUserIds(userIds)
                .forEach(row -> capitals.merge(row.getUserId(), row.getBalance(), BigDecimal::add));
        btcRepository.findAllByUserIds(userIds)
                .forEach(row -> capitals.merge(row.getUserId(), row.getBtc().heldMargin(), BigDecimal::add));
        userIds.forEach(userId -> capitals.merge(userId, reservedMarginOf(userId), BigDecimal::add));
        return capitals;
    }

    private BigDecimal reservedMarginOf(Long userId) {
        try {
            return limitOrderRepository.findByUserId(userId).stream()
                    .filter(Order::isBuy)
                    .map(Order::getMargin)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
        } catch (Exception e) {
            // 미체결 주문을 읽지 못해도 순위 조회는 계속한다. 이 사용자의 수익률 분모만 조금 작아진다.
            log.warn("미체결 주문 증거금을 읽지 못했습니다. - User: {}, Error: {}", userId, e.getMessage());
            return BigDecimal.ZERO;
        }
    }
}
