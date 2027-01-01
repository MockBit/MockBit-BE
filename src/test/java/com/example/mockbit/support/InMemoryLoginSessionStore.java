package com.example.mockbit.support;

import com.example.mockbit.common.auth.application.LoginSessionStore;

import java.time.Duration;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 테스트에서 Redis 없이 로그인 세션을 기억한다. 세션 수 한도와 만료 시간은 다루지 않는다.
 */
public class InMemoryLoginSessionStore implements LoginSessionStore {

    private final Map<Long, Set<String>> sessions = new ConcurrentHashMap<>();

    @Override
    public synchronized Set<String> save(Long userId, String sessionId, Duration timeToLive) {
        sessions.computeIfAbsent(userId, key -> new LinkedHashSet<>()).add(sessionId);
        return Set.of();
    }

    @Override
    public synchronized boolean exists(Long userId, String sessionId) {
        return sessions.getOrDefault(userId, Set.of()).contains(sessionId);
    }

    @Override
    public synchronized boolean remove(Long userId, String sessionId) {
        Set<String> userSessions = sessions.get(userId);
        return userSessions != null && userSessions.remove(sessionId);
    }

    @Override
    public synchronized Set<String> removeAllExcept(Long userId, String sessionIdToKeep) {
        if (sessionIdToKeep == null) {
            return removeAll(userId);
        }
        Set<String> userSessions = sessions.get(userId);
        if (userSessions == null) {
            return new LinkedHashSet<>();
        }
        Set<String> removed = new LinkedHashSet<>(userSessions);
        removed.remove(sessionIdToKeep);
        userSessions.removeAll(removed);
        return removed;
    }

    @Override
    public synchronized Set<String> removeAll(Long userId) {
        Set<String> removed = sessions.remove(userId);
        return removed == null ? new LinkedHashSet<>() : new LinkedHashSet<>(removed);
    }

    /** 이 사용자의 살아 있는 세션 번호들. 테스트에서 확인할 때 쓴다. */
    public synchronized Set<String> sessionsOf(Long userId) {
        return new LinkedHashSet<>(sessions.getOrDefault(userId, Set.of()));
    }
}
