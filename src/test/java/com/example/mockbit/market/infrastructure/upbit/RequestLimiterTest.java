package com.example.mockbit.market.infrastructure.upbit;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 실제로 자지 않고, 자는 만큼 가짜 시계를 돌린다.
 */
class RequestLimiterTest {

    private static final Duration INTERVAL = Duration.ofMillis(200);
    private static final Duration MAX_WAIT = Duration.ofSeconds(2);

    private final AtomicLong now = new AtomicLong(-5_000_000_000L);
    private final List<Long> sleeps = new ArrayList<>();
    private final RequestLimiter limiter = new RequestLimiter(INTERVAL, now::get, nanos -> {
        sleeps.add(nanos);
        now.addAndGet(nanos);
    });

    private void pass(Duration duration) {
        now.addAndGet(duration.toNanos());
    }

    @Test
    void 쉬고_있었으면_기다리지_않고_보낸다() {
        assertThat(limiter.tryAcquire(MAX_WAIT)).isTrue();

        assertThat(sleeps).isEmpty();
    }

    @Test
    void 잇따라_보내면_사이를_띄운다() {
        limiter.tryAcquire(MAX_WAIT);
        pass(Duration.ofMillis(50));

        assertThat(limiter.tryAcquire(MAX_WAIT)).isTrue();
        assertThat(limiter.tryAcquire(MAX_WAIT)).isTrue();

        assertThat(sleeps).containsExactly(Duration.ofMillis(150).toNanos(), INTERVAL.toNanos());
    }

    @Test
    void 사이가_충분히_벌어졌으면_기다리지_않는다() {
        limiter.tryAcquire(MAX_WAIT);
        pass(INTERVAL);
        limiter.tryAcquire(MAX_WAIT);
        pass(Duration.ofSeconds(30));

        assertThat(limiter.tryAcquire(MAX_WAIT)).isTrue();

        assertThat(sleeps).isEmpty();
    }

    @Test
    void 한꺼번에_몰려도_보내는_시각은_고르게_벌어진다() {
        // 여러 요청이 동시에 차례를 잡는 상황: 아무도 자지 않은 채(시계가 그대로인 채) 잇따라 차례를 잡는다.
        List<Long> waits = new ArrayList<>();
        RequestLimiter crowded = new RequestLimiter(INTERVAL, now::get, waits::add);

        for (int i = 0; i < 8; i++) {
            assertThat(crowded.tryAcquire(MAX_WAIT)).isTrue();
        }

        assertThat(waits).containsExactly(
                Duration.ofMillis(200).toNanos(), Duration.ofMillis(400).toNanos(), Duration.ofMillis(600).toNanos(),
                Duration.ofMillis(800).toNanos(), Duration.ofMillis(1000).toNanos(), Duration.ofMillis(1200).toNanos(),
                Duration.ofMillis(1400).toNanos());
    }

    @Test
    void 기다릴_수_있는_시간보다_오래_걸리면_자지_않고_포기한다() {
        List<Long> waits = new ArrayList<>();
        RequestLimiter crowded = new RequestLimiter(INTERVAL, now::get, waits::add);
        for (int i = 0; i <= 10; i++) {
            assertThat(crowded.tryAcquire(MAX_WAIT)).isTrue();
        }

        // 열두 번째는 2.2초를 기다려야 한다.
        assertThat(crowded.tryAcquire(MAX_WAIT)).isFalse();

        assertThat(waits).hasSize(10);
    }

    @Test
    void 포기한_요청은_차례를_차지하지_않는다() {
        limiter.tryAcquire(MAX_WAIT);
        assertThat(limiter.tryAcquire(Duration.ZERO)).isFalse();
        assertThat(limiter.tryAcquire(Duration.ZERO)).isFalse();

        assertThat(limiter.tryAcquire(MAX_WAIT)).isTrue();

        assertThat(sleeps).containsExactly(INTERVAL.toNanos());
    }

    @Test
    void 쉬라고_하면_그동안은_차례를_주지_않는다() {
        limiter.tryAcquire(MAX_WAIT);
        limiter.pause(Duration.ofSeconds(1));

        assertThat(limiter.tryAcquire(Duration.ofMillis(900))).isFalse();
        assertThat(limiter.tryAcquire(MAX_WAIT)).isTrue();

        assertThat(sleeps).containsExactly(Duration.ofSeconds(1).toNanos());
    }

    @Test
    void 쉬는_시간이_이미_잡힌_차례보다_짧으면_차례를_당기지_않는다() {
        List<Long> waits = new ArrayList<>();
        RequestLimiter crowded = new RequestLimiter(INTERVAL, now::get, waits::add);
        for (int i = 0; i < 6; i++) {
            crowded.tryAcquire(MAX_WAIT);
        }

        crowded.pause(Duration.ofMillis(300));
        crowded.tryAcquire(MAX_WAIT);

        assertThat(waits).last().isEqualTo(Duration.ofMillis(1200).toNanos());
    }

    @Test
    void 기다리다_깨면_포기하고_깨웠다는_표시를_남긴다() {
        RequestLimiter interrupted = new RequestLimiter(INTERVAL, now::get, nanos -> {
            throw new InterruptedException();
        });
        interrupted.tryAcquire(MAX_WAIT);

        try {
            assertThat(interrupted.tryAcquire(MAX_WAIT)).isFalse();
            assertThat(Thread.currentThread().isInterrupted()).isTrue();
        } finally {
            Thread.interrupted();
        }
    }
}
