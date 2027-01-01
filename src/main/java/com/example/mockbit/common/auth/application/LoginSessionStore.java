package com.example.mockbit.common.auth.application;

import java.time.Duration;
import java.util.Set;

/**
 * 서버가 기억하는 로그인 세션. 토큰이 유효해도 여기에 없는 세션이면 로그인 상태가 아니다.
 * 한 사용자가 여러 기기에서 동시에 로그인할 수 있다.
 */
public interface LoginSessionStore {

    /**
     * 새 세션을 기억한다. 한 사용자의 세션이 한도를 넘으면 가장 오래된 것부터 지운다.
     *
     * @return 한도를 넘어 지워진 세션 번호들
     */
    Set<String> save(Long userId, String sessionId, Duration timeToLive);

    boolean exists(Long userId, String sessionId);

    /**
     * 살아 있는 세션의 남은 기간을 지금부터 timeToLive로 다시 잡는다. 없는 세션을 만들어 내지는 않는다.
     *
     * @return 늘렸으면 true. 세션이 없거나(로그아웃 등) 이미 끝났으면 false
     */
    default boolean extend(Long userId, String sessionId, Duration timeToLive) {
        return false;
    }

    /**
     * @return 지운 세션이 있었으면 true
     */
    boolean remove(Long userId, String sessionId);

    /**
     * 한 세션만 남기고 모두 지운다. 남길 세션이 null이면 모두 지운다.
     *
     * @return 지워진 세션 번호들
     */
    Set<String> removeAllExcept(Long userId, String sessionIdToKeep);

    /**
     * @return 지워진 세션 번호들
     */
    Set<String> removeAll(Long userId);
}
