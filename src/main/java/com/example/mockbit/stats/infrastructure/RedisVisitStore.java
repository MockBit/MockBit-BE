package com.example.mockbit.stats.infrastructure;

import com.example.mockbit.common.auth.application.VisitRecorder;
import com.example.mockbit.stats.application.VisitStats;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 날짜별 방문자를 Redis의 HyperLogLog에 모은다. 날짜마다 키 하나를 쓰고, 여러 날을 합쳐 세어도 같은 사용자는 한 번만 센다.
 * 센 값은 근사값이다(오차 1% 안팎). 키는 RETENTION이 지나면 사라진다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RedisVisitStore implements VisitRecorder, VisitStats {

    /** 통계에서 볼 수 있는 가장 긴 기간(90일)보다 조금 길게 둔다. */
    static final Duration RETENTION = Duration.ofDays(100);

    private static final String KEY_PREFIX = "visitors:";

    private final StringRedisTemplate redisTemplate;
    private final Clock clock;
    /** 사용자별로 마지막에 적은 날. 같은 날 다시 온 요청은 Redis에 가지 않는다. */
    private final Map<Long, LocalDate> lastRecorded = new ConcurrentHashMap<>();

    @Override
    public void recordVisit(Long userId) {
        if (userId == null) {
            return;
        }
        LocalDate today = LocalDate.now(clock);
        if (today.equals(lastRecorded.get(userId))) {
            return;
        }
        try {
            String key = keyOf(today);
            redisTemplate.opsForHyperLogLog().add(key, String.valueOf(userId));
            redisTemplate.expire(key, RETENTION);
            lastRecorded.put(userId, today);
        } catch (RuntimeException e) {
            log.warn("방문 기록을 남기지 못했습니다. - User: {}, Error: {}", userId, e.getMessage());
        }
    }

    @Override
    public long visitorsOn(LocalDate date) {
        return count(keyOf(date));
    }

    @Override
    public long visitorsBetween(LocalDate from, LocalDate to) {
        if (to.isBefore(from)) {
            return 0;
        }
        return count(from.datesUntil(to.plusDays(1)).map(this::keyOf).toArray(String[]::new));
    }

    private long count(String... keys) {
        Long size = redisTemplate.opsForHyperLogLog().size(keys);
        return size == null ? 0 : size;
    }

    private String keyOf(LocalDate date) {
        return KEY_PREFIX + date;
    }
}
