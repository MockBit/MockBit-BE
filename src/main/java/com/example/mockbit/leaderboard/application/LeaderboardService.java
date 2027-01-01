package com.example.mockbit.leaderboard.application;

import com.example.mockbit.account.domain.repository.AccountRepository;
import com.example.mockbit.account.domain.repository.PositionRepository;
import com.example.mockbit.account.domain.repository.RealizedProfitRepository.UserProfitSummary;
import com.example.mockbit.account.domain.repository.RealizedProfitRepository;
import com.example.mockbit.leaderboard.application.response.LeaderboardAppResponse;
import com.example.mockbit.leaderboard.application.response.LeaderboardEntryAppResponse;
import com.example.mockbit.leaderboard.application.response.MyRankAppResponse;
import com.example.mockbit.order.domain.Order;
import com.example.mockbit.order.domain.repository.LimitOrderRepository;
import com.example.mockbit.user.application.ProfileImageUrl;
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
import java.util.function.Function;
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
    private final PositionRepository positionRepository;
    private final UserRepository userRepository;
    private final LimitOrderRepository limitOrderRepository;
    private final Clock clock;

    /**
     * @param viewerId 보는 사람. 로그아웃 상태면 null이고, 그때는 내 순위를 담지 않는다.
     */
    @Transactional(readOnly = true)
    public LeaderboardAppResponse getLeaderboard(LeaderboardPeriod period, LeaderboardSort sort, int limit, Long viewerId) {
        ZonedDateTime startAt = period.startOf(ZonedDateTime.now(clock));
        List<UserProfitSummary> summaries = realizedProfitRepository.sumByUserSince(startAt.toInstant());

        Set<Long> userIds = summaries.stream().map(UserProfitSummary::getUserId).collect(Collectors.toSet());
        Map<Long, User> users = usersOf(userIds);
        Map<Long, BigDecimal> capitals = currentCapitalsOf(userIds);

        List<LeaderboardEntry> ranked = summaries.stream()
                .filter(summary -> users.containsKey(summary.getUserId()))
                .map(summary -> LeaderboardEntry.of(
                        summary.getUserId(),
                        users.get(summary.getUserId()).getNickname().getValue(),
                        summary.getProfitAmount(),
                        summary.getTradeCount(),
                        capitals.getOrDefault(summary.getUserId(), BigDecimal.ZERO)))
                .sorted(sort.comparator())
                .toList();

        int shown = Math.min(ranked.size(), Math.min(Math.max(limit, 1), MAX_LIMIT));
        List<LeaderboardEntryAppResponse> entries = new ArrayList<>();
        for (int i = 0; i < shown; i++) {
            LeaderboardEntry entry = ranked.get(i);
            entries.add(LeaderboardEntryAppResponse.of(i + 1, entry, ProfileImageUrl.of(users.get(entry.userId()))));
        }
        return new LeaderboardAppResponse(
                period.name(),
                sort.name(),
                DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(startAt),
                ranked.size(),
                myRankOf(viewerId, ranked, users),
                entries
        );
    }

    /**
     * 내 순위는 보여 주는 개수와 상관없이 전체에서 센다.
     * 이 기간에 닫은 포지션이 없으면 순위 없이 내 정보만 담는다.
     */
    private MyRankAppResponse myRankOf(Long viewerId, List<LeaderboardEntry> ranked, Map<Long, User> rankedUsers) {
        if (viewerId == null) {
            return null;
        }
        for (int i = 0; i < ranked.size(); i++) {
            LeaderboardEntry entry = ranked.get(i);
            if (entry.userId().equals(viewerId)) {
                return MyRankAppResponse.ranked(i + 1, entry, ProfileImageUrl.of(rankedUsers.get(viewerId)));
            }
        }
        return userRepository.findById(viewerId)
                .map(MyRankAppResponse::unranked)
                .orElse(null);
    }

    private Map<Long, User> usersOf(Set<Long> userIds) {
        if (userIds.isEmpty()) {
            return Map.of();
        }
        return userRepository.findAllById(userIds).stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));
    }

    /**
     * 사용자별 현재 자산 = 잔고 + 모든 종목의 보유 포지션 증거금 + 미체결 지정가 매수에 묶인 증거금.
     */
    private Map<Long, BigDecimal> currentCapitalsOf(Set<Long> userIds) {
        Map<Long, BigDecimal> capitals = new HashMap<>();
        if (userIds.isEmpty()) {
            return capitals;
        }
        accountRepository.findBalancesByUserIds(userIds)
                .forEach(row -> capitals.merge(row.getUserId(), row.getBalance(), BigDecimal::add));
        positionRepository.findAllByUserIds(userIds)
                .forEach(row -> capitals.merge(row.getUserId(), row.getPosition().heldMargin(), BigDecimal::add));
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
