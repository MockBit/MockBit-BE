package com.example.mockbit.stats.application;

import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.community.domain.ReportStatus;
import com.example.mockbit.community.domain.repository.CommentRepository;
import com.example.mockbit.community.domain.repository.PostRepository;
import com.example.mockbit.community.domain.repository.ReportRepository;
import com.example.mockbit.community.domain.repository.SuspensionRepository;
import com.example.mockbit.order.domain.repository.OrderResultRepository;
import com.example.mockbit.stats.application.response.UsageStatsAppResponse;
import com.example.mockbit.stats.application.response.UsageStatsAppResponse.Daily;
import com.example.mockbit.stats.application.response.UsageStatsAppResponse.Summary;
import com.example.mockbit.user.domain.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 관리자가 보는 서비스 이용 통계: 가입자, 방문자, 글, 댓글, 체결 건수의 합계와 일별 추이.
 * 날짜의 경계는 서비스 시간(한국 시간) 기준이다.
 */
@Service
@RequiredArgsConstructor
public class UsageStatsService {

    static final int DEFAULT_DAYS = 30;
    static final int MIN_DAYS = 7;
    static final int MAX_DAYS = 90;

    private final UserRepository userRepository;
    private final PostRepository postRepository;
    private final CommentRepository commentRepository;
    private final OrderResultRepository orderResultRepository;
    private final ReportRepository reportRepository;
    private final SuspensionRepository suspensionRepository;
    private final VisitStats visitStats;
    private final Clock clock;

    /**
     * @param daysParam 일별 추이에 담을 날 수(오늘 포함). 비어 있으면 30일
     */
    @Transactional(readOnly = true)
    public UsageStatsAppResponse getStats(String daysParam) {
        int days = parseDays(daysParam);
        ZoneId zone = clock.getZone();
        Instant now = clock.instant();
        LocalDate today = LocalDate.now(clock);
        LocalDate first = today.minusDays(days - 1L);
        Instant from = first.atStartOfDay(zone).toInstant();

        Map<LocalDate, Long> newUsers = countByDate(userRepository.findCreatedAtSince(from), zone);
        Map<LocalDate, Long> posts = countByDate(postRepository.findCreatedAtSince(from), zone);
        Map<LocalDate, Long> comments = countByDate(commentRepository.findCreatedAtSince(from), zone);
        Map<LocalDate, Long> trades = countByDate(orderResultRepository.findCreatedAtSince(from), zone);

        List<Daily> daily = first.datesUntil(today.plusDays(1))
                .map(date -> new Daily(
                        date.toString(),
                        newUsers.getOrDefault(date, 0L),
                        visitStats.visitorsOn(date),
                        posts.getOrDefault(date, 0L),
                        comments.getOrDefault(date, 0L),
                        trades.getOrDefault(date, 0L)))
                .toList();
        Daily todayRow = daily.get(daily.size() - 1);

        Summary summary = new Summary(
                userRepository.count(),
                todayRow.newUsers(),
                todayRow.visitors(),
                visitStats.visitorsBetween(today.minusDays(6), today),
                visitStats.visitorsBetween(today.minusDays(29), today),
                postRepository.count(),
                todayRow.posts(),
                commentRepository.count(),
                todayRow.comments(),
                orderResultRepository.count(),
                todayRow.trades(),
                reportRepository.countByStatus(ReportStatus.PENDING),
                suspensionRepository.countActive(now));
        return new UsageStatsAppResponse(now.toString(), days, summary, daily);
    }

    private int parseDays(String daysParam) {
        if (daysParam == null || daysParam.isBlank()) {
            return DEFAULT_DAYS;
        }
        try {
            int days = Integer.parseInt(daysParam.strip());
            if (days < MIN_DAYS || days > MAX_DAYS) {
                throw new MockBitException(MockbitErrorCode.INVALID_STATS_CONDITION);
            }
            return days;
        } catch (NumberFormatException e) {
            throw new MockBitException(MockbitErrorCode.INVALID_STATS_CONDITION);
        }
    }

    private Map<LocalDate, Long> countByDate(List<Instant> moments, ZoneId zone) {
        return moments.stream()
                .filter(Objects::nonNull)
                .map(moment -> moment.atZone(zone).toLocalDate())
                .collect(Collectors.groupingBy(Function.identity(), Collectors.counting()));
    }
}
