package com.example.mockbit.stats;

import com.example.mockbit.stats.infrastructure.RedisVisitStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.HyperLogLogOperations;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class RedisVisitStoreTest {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    /** 한국 시간으로 2027-01-01 12:00 */
    private static final Instant NOON = Instant.parse("2027-01-01T03:00:00Z");
    private static final String TODAY_KEY = "visitors:2027-01-01";

    /** 시각을 옮길 수 있는 시계 */
    private static final class MovableClock extends Clock {

        private Instant now;

        private MovableClock(Instant now) {
            this.now = now;
        }

        @Override
        public ZoneId getZone() {
            return SEOUL;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    private StringRedisTemplate redisTemplate;
    private HyperLogLogOperations<String, String> hyperLogLog;
    private MovableClock clock;
    private RedisVisitStore store;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        redisTemplate = mock(StringRedisTemplate.class);
        hyperLogLog = mock(HyperLogLogOperations.class);
        when(redisTemplate.opsForHyperLogLog()).thenReturn(hyperLogLog);
        clock = new MovableClock(NOON);
        store = new RedisVisitStore(redisTemplate, clock);
    }

    @Test
    void 방문을_그날의_키에_사용자_번호로_적고_100일_뒤에_사라지게_한다() {
        store.recordVisit(7L);

        verify(hyperLogLog).add(TODAY_KEY, "7");
        verify(redisTemplate).expire(TODAY_KEY, Duration.ofDays(100));
    }

    @Test
    void 같은_날_다시_온_사용자는_Redis에_또_적지_않는다() {
        store.recordVisit(7L);
        store.recordVisit(7L);
        store.recordVisit(7L);

        verify(hyperLogLog, times(1)).add(TODAY_KEY, "7");
        verify(redisTemplate, times(1)).expire(TODAY_KEY, Duration.ofDays(100));
    }

    @Test
    void 다른_사용자는_같은_날이어도_각자_적는다() {
        store.recordVisit(7L);
        store.recordVisit(8L);

        verify(hyperLogLog).add(TODAY_KEY, "7");
        verify(hyperLogLog).add(TODAY_KEY, "8");
    }

    @Test
    void 날짜는_한국_시간_자정에_바뀌고_날이_바뀌면_새_키에_다시_적는다() {
        // 한국 시간 2027-01-01 23:59:59
        clock.now = Instant.parse("2027-01-01T14:59:59Z");
        store.recordVisit(7L);
        // 한국 시간 2027-01-02 00:00:00. UTC로는 아직 1월 1일이다.
        clock.now = Instant.parse("2027-01-01T15:00:00Z");
        store.recordVisit(7L);
        store.recordVisit(7L);

        verify(hyperLogLog, times(1)).add(TODAY_KEY, "7");
        verify(hyperLogLog, times(1)).add("visitors:2027-01-02", "7");
        verify(redisTemplate).expire("visitors:2027-01-02", Duration.ofDays(100));
    }

    @Test
    void 로그인하지_않은_요청은_적지_않는다() {
        store.recordVisit(null);

        verifyNoInteractions(redisTemplate, hyperLogLog);
    }

    @Test
    void Redis가_실패해도_예외를_밖으로_던지지_않고_다음_요청에서_다시_적는다() {
        when(hyperLogLog.add(TODAY_KEY, "7"))
                .thenThrow(new RedisConnectionFailureException("연결 실패"))
                .thenReturn(1L);

        assertThatCode(() -> store.recordVisit(7L)).doesNotThrowAnyException();
        store.recordVisit(7L);
        store.recordVisit(7L);

        // 실패한 첫 번째와 성공한 두 번째. 세 번째는 이미 적었으니 가지 않는다.
        verify(hyperLogLog, times(2)).add(TODAY_KEY, "7");
        verify(redisTemplate, times(1)).expire(TODAY_KEY, Duration.ofDays(100));
    }

    @Test
    void 하루의_방문자_수는_그날의_키에서_읽는다() {
        when(hyperLogLog.size("visitors:2026-12-31")).thenReturn(42L);

        assertThat(store.visitorsOn(LocalDate.of(2026, 12, 31))).isEqualTo(42);
        assertThat(store.visitorsOn(LocalDate.of(2026, 12, 30))).isZero();
    }

    @Test
    void 기간의_방문자_수는_두_날짜를_모두_포함한_키들을_합쳐서_센다() {
        when(hyperLogLog.size("visitors:2026-12-30", "visitors:2026-12-31", "visitors:2027-01-01")).thenReturn(15L);

        assertThat(store.visitorsBetween(LocalDate.of(2026, 12, 30), LocalDate.of(2027, 1, 1))).isEqualTo(15);

        verify(hyperLogLog).size("visitors:2026-12-30", "visitors:2026-12-31", "visitors:2027-01-01");
        verifyNoMoreInteractions(hyperLogLog);
    }

    @Test
    void 하루짜리_기간은_그날_하나만_센다() {
        when(hyperLogLog.size(TODAY_KEY)).thenReturn(6L);

        assertThat(store.visitorsBetween(LocalDate.of(2027, 1, 1), LocalDate.of(2027, 1, 1))).isEqualTo(6);
    }

    @Test
    void 끝이_시작보다_앞선_기간은_Redis를_읽지_않고_0이다() {
        assertThat(store.visitorsBetween(LocalDate.of(2027, 1, 2), LocalDate.of(2027, 1, 1))).isZero();

        verifyNoInteractions(redisTemplate, hyperLogLog);
    }

    @Test
    void Redis가_값을_주지_않으면_0으로_본다() {
        when(hyperLogLog.size(TODAY_KEY)).thenReturn(null);

        assertThat(store.visitorsOn(LocalDate.of(2027, 1, 1))).isZero();
    }
}
