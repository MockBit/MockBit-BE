package com.example.mockbit.common.auth.infrastructure;

import com.example.mockbit.common.auth.application.LoginSessionStore;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.connection.RedisZSetCommands;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ZSetOperations;
import org.springframework.data.redis.serializer.RedisSerializer;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 로그인 세션을 Redis에 기억한다.
 * 사용자마다 정렬 집합 하나를 쓰고, 세션 번호에 만료 시각(밀리초)을 점수로 붙인다. 점수가 작을수록 오래된 로그인이다.
 */
@Component
@RequiredArgsConstructor
public class RedisLoginSessionStore implements LoginSessionStore {

    /** 한 사용자가 동시에 로그인해 둘 수 있는 기기 수 */
    public static final int MAX_SESSIONS_PER_USER = 10;

    private static final String KEY_PREFIX = "login-sessions:";

    private final StringRedisTemplate redisTemplate;
    private final Clock clock;

    @Override
    public Set<String> save(Long userId, String sessionId, Duration timeToLive) {
        String key = keyOf(userId);
        long now = clock.millis();
        ZSetOperations<String, String> sessions = redisTemplate.opsForZSet();

        sessions.removeRangeByScore(key, Double.NEGATIVE_INFINITY, now);
        sessions.add(key, sessionId, now + timeToLive.toMillis());

        Set<String> evicted = Set.of();
        Long count = sessions.zCard(key);
        if (count != null && count > MAX_SESSIONS_PER_USER) {
            Set<String> oldest = sessions.range(key, 0, count - MAX_SESSIONS_PER_USER - 1);
            if (oldest != null && !oldest.isEmpty()) {
                sessions.remove(key, oldest.toArray());
                evicted = oldest;
            }
        }
        redisTemplate.expire(key, timeToLive);
        return evicted;
    }

    @Override
    public boolean exists(Long userId, String sessionId) {
        Double expiresAt = redisTemplate.opsForZSet().score(keyOf(userId), sessionId);
        return expiresAt != null && expiresAt > clock.millis();
    }

    @Override
    public boolean extend(Long userId, String sessionId, Duration timeToLive) {
        String key = keyOf(userId);
        long now = clock.millis();
        Double expiresAt = redisTemplate.opsForZSet().score(key, sessionId);
        if (expiresAt == null || expiresAt <= now) {
            return false;
        }
        // XX: 이미 있는 세션의 점수만 고친다. 위의 확인과 이 갱신 사이에 로그아웃으로 지워진 세션이 되살아나지 않는다.
        RedisSerializer<String> serializer = redisTemplate.getStringSerializer();
        Boolean extended = redisTemplate.execute((RedisCallback<Boolean>) connection -> connection.zSetCommands().zAdd(
                serializer.serialize(key),
                now + timeToLive.toMillis(),
                serializer.serialize(sessionId),
                RedisZSetCommands.ZAddArgs.ifExists().ch()));
        if (!Boolean.TRUE.equals(extended)) {
            return false;
        }
        redisTemplate.expire(key, timeToLive);
        return true;
    }

    @Override
    public boolean remove(Long userId, String sessionId) {
        Long removed = redisTemplate.opsForZSet().remove(keyOf(userId), sessionId);
        return removed != null && removed > 0;
    }

    @Override
    public Set<String> removeAllExcept(Long userId, String sessionIdToKeep) {
        if (sessionIdToKeep == null) {
            return removeAll(userId);
        }
        String key = keyOf(userId);
        Set<String> others = allOf(key);
        others.remove(sessionIdToKeep);
        if (!others.isEmpty()) {
            redisTemplate.opsForZSet().remove(key, others.toArray());
        }
        return others;
    }

    @Override
    public Set<String> removeAll(Long userId) {
        String key = keyOf(userId);
        Set<String> all = allOf(key);
        redisTemplate.delete(key);
        return all;
    }

    private Set<String> allOf(String key) {
        Set<String> all = redisTemplate.opsForZSet().range(key, 0, -1);
        return all == null ? new LinkedHashSet<>() : new LinkedHashSet<>(all);
    }

    private String keyOf(Long userId) {
        return KEY_PREFIX + userId;
    }
}
