package com.example.mockbit.stats;

import com.example.mockbit.common.config.TimeConfig;
import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.community.domain.ReportStatus;
import com.example.mockbit.community.domain.repository.CommentRepository;
import com.example.mockbit.community.domain.repository.PostRepository;
import com.example.mockbit.community.domain.repository.ReportRepository;
import com.example.mockbit.community.domain.repository.SuspensionRepository;
import com.example.mockbit.order.domain.repository.OrderResultRepository;
import com.example.mockbit.stats.application.UsageStatsService;
import com.example.mockbit.stats.application.VisitStats;
import com.example.mockbit.stats.application.response.UsageStatsAppResponse;
import com.example.mockbit.stats.application.response.UsageStatsAppResponse.Daily;
import com.example.mockbit.stats.application.response.UsageStatsAppResponse.Summary;
import com.example.mockbit.user.domain.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class UsageStatsServiceTest {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    /** 한국 시간으로 2027-01-01 12:00 */
    private static final Instant NOON = Instant.parse("2027-01-01T03:00:00Z");
    private static final LocalDate TODAY = LocalDate.of(2027, 1, 1);
    /** 한국 시간으로 2027-01-01 00:00 */
    private static final Instant TODAY_MIDNIGHT = Instant.parse("2026-12-31T15:00:00Z");

    private UserRepository userRepository;
    private PostRepository postRepository;
    private CommentRepository commentRepository;
    private OrderResultRepository orderResultRepository;
    private ReportRepository reportRepository;
    private SuspensionRepository suspensionRepository;
    private VisitStats visitStats;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        postRepository = mock(PostRepository.class);
        commentRepository = mock(CommentRepository.class);
        orderResultRepository = mock(OrderResultRepository.class);
        reportRepository = mock(ReportRepository.class);
        suspensionRepository = mock(SuspensionRepository.class);
        visitStats = mock(VisitStats.class);
    }

    private UsageStatsService serviceAt(Instant now) {
        return new UsageStatsService(userRepository, postRepository, commentRepository, orderResultRepository,
                reportRepository, suspensionRepository, visitStats, Clock.fixed(now, SEOUL));
    }

    private static Daily row(UsageStatsAppResponse response, String date) {
        return response.daily().stream().filter(daily -> daily.date().equals(date)).findFirst().orElseThrow();
    }

    /* 조회 기간 */

    @Test
    void 기간을_생략하면_오늘을_포함한_30일치를_오래된_날부터_준다() {
        for (String days : new String[]{null, "", "   "}) {
            UsageStatsAppResponse response = serviceAt(NOON).getStats(days);

            assertThat(response.days()).isEqualTo(30);
            assertThat(response.daily()).hasSize(30);
            assertThat(response.daily().get(0).date()).isEqualTo("2026-12-03");
            assertThat(response.daily().get(28).date()).isEqualTo("2026-12-31");
            assertThat(response.daily().get(29).date()).isEqualTo("2027-01-01");
        }
    }

    @Test
    void 일별_추이는_빠진_날_없이_하루씩_이어진다() {
        List<Daily> daily = serviceAt(NOON).getStats("90").daily();

        assertThat(daily).hasSize(90);
        for (int index = 0; index < daily.size(); index++) {
            assertThat(daily.get(index).date()).isEqualTo(TODAY.minusDays(89 - index).toString());
        }
    }

    @Test
    void 기간은_7일부터_90일까지_고를_수_있다() {
        for (String days : new String[]{"7", "8", "30", "89", "90", " 14 "}) {
            UsageStatsAppResponse response = serviceAt(NOON).getStats(days);
            int expected = Integer.parseInt(days.strip());

            assertThat(response.days()).isEqualTo(expected);
            assertThat(response.daily()).hasSize(expected);
            assertThat(response.daily().get(0).date()).isEqualTo(TODAY.minusDays(expected - 1).toString());
            assertThat(response.daily().get(expected - 1).date()).isEqualTo("2027-01-01");
        }
    }

    @Test
    void 기간이_7일보다_짧거나_90일보다_길거나_숫자가_아니면_아무것도_읽지_않고_거부한다() {
        for (String days : new String[]{"6", "91", "0", "-7", "1", "365", "abc", "7.5", "7일", "99999999999"}) {
            assertThatThrownBy(() -> serviceAt(NOON).getStats(days))
                    .as("days=%s", days)
                    .isInstanceOf(MockBitException.class)
                    .hasMessage("올바르지 않은 통계 조회 조건입니다.")
                    .extracting("errorCode").isEqualTo(MockbitErrorCode.INVALID_STATS_CONDITION);
        }

        verifyNoInteractions(userRepository, postRepository, commentRepository, orderResultRepository,
                reportRepository, suspensionRepository, visitStats);
    }

    @Test
    void 기간의_첫날_한국_시간_자정부터_만들어진_것을_읽는다() {
        serviceAt(NOON).getStats("7");

        // 7일치의 첫날은 2026-12-26이고, 한국 시간 자정은 UTC로 전날 15시다.
        Instant from = Instant.parse("2026-12-25T15:00:00Z");
        verify(userRepository).findCreatedAtSince(from);
        verify(postRepository).findCreatedAtSince(from);
        verify(commentRepository).findCreatedAtSince(from);
        verify(orderResultRepository).findCreatedAtSince(from);
    }

    /* 날짜의 경계 */

    @Test
    void 날짜는_UTC가_아니라_한국_시간_자정을_경계로_나눈다() {
        Instant justBeforeMidnight = TODAY_MIDNIGHT.minusMillis(1);
        Instant atMidnight = TODAY_MIDNIGHT;
        Instant justAfterMidnight = TODAY_MIDNIGHT.plusMillis(1);
        when(postRepository.findCreatedAtSince(any()))
                .thenReturn(List.of(justBeforeMidnight, atMidnight, justAfterMidnight));

        UsageStatsAppResponse response = serviceAt(NOON).getStats("7");

        // UTC로는 셋 다 2026-12-31이지만, 한국 시간으로는 하나만 어제다.
        assertThat(row(response, "2026-12-31").posts()).isEqualTo(1);
        assertThat(row(response, "2027-01-01").posts()).isEqualTo(2);
        assertThat(response.summary().postsToday()).isEqualTo(2);
    }

    @Test
    void 한국_시간으로_날이_바뀐_직후에는_UTC_날짜가_어제여도_오늘이_새_날이다() {
        // 한국 시간 2027-01-01 00:00:01, UTC로는 아직 2026-12-31이다.
        Instant justAfterMidnight = TODAY_MIDNIGHT.plusSeconds(1);
        when(userRepository.findCreatedAtSince(any()))
                .thenReturn(List.of(TODAY_MIDNIGHT.minusSeconds(1), TODAY_MIDNIGHT.plusMillis(500)));

        UsageStatsAppResponse response = serviceAt(justAfterMidnight).getStats("7");

        assertThat(response.daily().get(6).date()).isEqualTo("2027-01-01");
        assertThat(response.daily().get(0).date()).isEqualTo("2026-12-26");
        assertThat(row(response, "2026-12-31").newUsers()).isEqualTo(1);
        assertThat(row(response, "2027-01-01").newUsers()).isEqualTo(1);
        assertThat(response.summary().newUsersToday()).isEqualTo(1);
        verify(userRepository).findCreatedAtSince(Instant.parse("2026-12-25T15:00:00Z"));
        verify(visitStats).visitorsBetween(LocalDate.of(2026, 12, 26), LocalDate.of(2027, 1, 1));
    }

    @Test
    void 한국_시간으로_날이_바뀌기_직전에는_아직_어제가_오늘이다() {
        // 한국 시간 2026-12-31 23:59:59
        Instant justBeforeMidnight = TODAY_MIDNIGHT.minusSeconds(1);
        when(orderResultRepository.findCreatedAtSince(any())).thenReturn(List.of(TODAY_MIDNIGHT.minusSeconds(2)));

        UsageStatsAppResponse response = serviceAt(justBeforeMidnight).getStats("7");

        assertThat(response.daily().get(6).date()).isEqualTo("2026-12-31");
        assertThat(response.daily().get(0).date()).isEqualTo("2026-12-25");
        assertThat(response.summary().tradesToday()).isEqualTo(1);
        verify(orderResultRepository).findCreatedAtSince(Instant.parse("2026-12-24T15:00:00Z"));
    }

    @Test
    void 기간의_첫날_자정에_만들어진_것은_첫날에_센다() {
        Instant firstDayMidnight = Instant.parse("2026-12-25T15:00:00Z");
        when(commentRepository.findCreatedAtSince(firstDayMidnight))
                .thenReturn(List.of(firstDayMidnight, firstDayMidnight.plusSeconds(86_399)));

        UsageStatsAppResponse response = serviceAt(NOON).getStats("7");

        assertThat(response.daily().get(0)).isEqualTo(new Daily("2026-12-26", 0, 0, 0, 2, 0));
    }

    /* 일별 추이 */

    @Test
    void 가입과_글과_댓글과_체결을_날짜별로_따로_센다() {
        Instant today = NOON.minusSeconds(3600);
        Instant yesterday = Instant.parse("2026-12-31T03:00:00Z");
        Instant threeDaysAgo = Instant.parse("2026-12-29T03:00:00Z");
        when(userRepository.findCreatedAtSince(any())).thenReturn(List.of(today, yesterday, yesterday));
        when(postRepository.findCreatedAtSince(any())).thenReturn(List.of(threeDaysAgo, today, today, today));
        when(commentRepository.findCreatedAtSince(any())).thenReturn(List.of(yesterday));
        when(orderResultRepository.findCreatedAtSince(any()))
                .thenReturn(List.of(threeDaysAgo, threeDaysAgo, yesterday, today, today));
        when(visitStats.visitorsOn(LocalDate.of(2026, 12, 29))).thenReturn(4L);
        when(visitStats.visitorsOn(LocalDate.of(2026, 12, 31))).thenReturn(9L);
        when(visitStats.visitorsOn(TODAY)).thenReturn(6L);

        UsageStatsAppResponse response = serviceAt(NOON).getStats("7");

        assertThat(response.daily()).containsExactly(
                new Daily("2026-12-26", 0, 0, 0, 0, 0),
                new Daily("2026-12-27", 0, 0, 0, 0, 0),
                new Daily("2026-12-28", 0, 0, 0, 0, 0),
                new Daily("2026-12-29", 0, 4, 1, 0, 2),
                new Daily("2026-12-30", 0, 0, 0, 0, 0),
                new Daily("2026-12-31", 2, 9, 0, 1, 1),
                new Daily("2027-01-01", 1, 6, 3, 0, 2));
    }

    @Test
    void 날짜마다_방문자_수를_한_번씩_읽는다() {
        serviceAt(NOON).getStats("7");

        for (int daysAgo = 0; daysAgo < 7; daysAgo++) {
            verify(visitStats, times(1)).visitorsOn(TODAY.minusDays(daysAgo));
        }
        verify(visitStats, never()).visitorsOn(TODAY.minusDays(7));
        verify(visitStats, never()).visitorsOn(TODAY.plusDays(1));
    }

    @Test
    void 만든_시각이_비어_있는_줄은_세지_않는다() {
        when(userRepository.findCreatedAtSince(any())).thenReturn(Arrays.asList(null, NOON.minusSeconds(60), null));

        UsageStatsAppResponse response = serviceAt(NOON).getStats("7");

        assertThat(response.summary().newUsersToday()).isEqualTo(1);
        assertThat(response.daily()).extracting(Daily::newUsers).containsExactly(0L, 0L, 0L, 0L, 0L, 0L, 1L);
    }

    /* 요약 */

    @Test
    void 요약에는_전체_합계와_오늘_값과_대기_중인_신고와_효력이_있는_정지를_담는다() {
        Instant today = NOON.minusSeconds(60);
        Instant yesterday = Instant.parse("2026-12-31T03:00:00Z");
        when(userRepository.count()).thenReturn(1200L);
        when(postRepository.count()).thenReturn(340L);
        when(commentRepository.count()).thenReturn(560L);
        when(orderResultRepository.count()).thenReturn(7800L);
        when(userRepository.findCreatedAtSince(any())).thenReturn(List.of(today, yesterday));
        when(postRepository.findCreatedAtSince(any())).thenReturn(List.of(today, today, yesterday));
        when(commentRepository.findCreatedAtSince(any())).thenReturn(List.of(today, today, today, yesterday));
        when(orderResultRepository.findCreatedAtSince(any())).thenReturn(List.of(today, today, today, today, yesterday));
        when(visitStats.visitorsOn(TODAY)).thenReturn(15L);
        when(visitStats.visitorsBetween(LocalDate.of(2026, 12, 26), TODAY)).thenReturn(70L);
        when(visitStats.visitorsBetween(LocalDate.of(2026, 12, 3), TODAY)).thenReturn(210L);
        when(reportRepository.countByStatus(ReportStatus.PENDING)).thenReturn(3L);
        when(suspensionRepository.countActive(NOON)).thenReturn(2L);

        UsageStatsAppResponse response = serviceAt(NOON).getStats("7");

        assertThat(response.summary()).isEqualTo(new Summary(1200, 1, 15, 70, 210, 340, 2, 560, 3, 7800, 4, 3, 2));
        // 요약의 '오늘'은 일별 추이의 마지막 줄과 같다.
        Daily last = response.daily().get(response.daily().size() - 1);
        assertThat(last).isEqualTo(new Daily("2027-01-01", 1, 15, 2, 3, 4));
    }

    @Test
    void 최근_7일과_30일_방문자는_고른_기간과_상관없이_오늘을_포함해_센다() {
        for (String days : new String[]{"7", "30", "90"}) {
            serviceAt(NOON).getStats(days);
        }

        verify(visitStats, times(3)).visitorsBetween(LocalDate.of(2026, 12, 26), TODAY);
        verify(visitStats, times(3)).visitorsBetween(LocalDate.of(2026, 12, 3), TODAY);
    }

    @Test
    void 대기_중인_신고만_세고_정지는_지금_시각을_기준으로_센다() {
        when(reportRepository.countByStatus(ReportStatus.PENDING)).thenReturn(3L);
        when(reportRepository.countByStatus(ReportStatus.RESOLVED)).thenReturn(100L);
        when(reportRepository.countByStatus(ReportStatus.DISMISSED)).thenReturn(200L);
        when(suspensionRepository.countActive(NOON)).thenReturn(2L);
        when(suspensionRepository.countActive(TODAY_MIDNIGHT)).thenReturn(50L);

        Summary summary = serviceAt(NOON).getStats(null).summary();

        assertThat(summary.pendingReports()).isEqualTo(3);
        assertThat(summary.activeSuspensions()).isEqualTo(2);
    }

    @Test
    void 아무_기록이_없어도_0으로_채운_통계를_준다() {
        UsageStatsAppResponse response = serviceAt(NOON).getStats("7");

        assertThat(response.summary()).isEqualTo(new Summary(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0));
        assertThat(response.daily()).hasSize(7).allSatisfy(daily -> {
            assertThat(daily.newUsers()).isZero();
            assertThat(daily.visitors()).isZero();
            assertThat(daily.posts()).isZero();
            assertThat(daily.comments()).isZero();
            assertThat(daily.trades()).isZero();
        });
    }

    @Test
    void 통계를_만든_시각을_UTC로_적는다() {
        assertThat(serviceAt(NOON).getStats(null).generatedAt()).isEqualTo("2027-01-01T03:00:00Z");
        assertThat(serviceAt(TODAY_MIDNIGHT.plusSeconds(1)).getStats(null).generatedAt()).isEqualTo("2026-12-31T15:00:01Z");
    }

    @Test
    void 서비스의_시계는_한국_시간이다() {
        assertThat(TimeConfig.SERVICE_ZONE).isEqualTo(SEOUL);
        assertThat(new TimeConfig().clock().getZone()).isEqualTo(SEOUL);
    }
}
