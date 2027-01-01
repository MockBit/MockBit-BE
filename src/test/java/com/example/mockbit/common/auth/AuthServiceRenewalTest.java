package com.example.mockbit.common.auth;

import com.example.mockbit.common.auth.application.AuthService;
import com.example.mockbit.common.auth.application.LoginSessionStore;
import com.example.mockbit.common.auth.application.VisitRecorder;
import com.example.mockbit.common.auth.infrastructure.JwtTokenProvider;
import com.example.mockbit.common.properties.JwtProperties;
import com.example.mockbit.support.InMemoryLoginSessionStore;
import com.example.mockbit.support.MutableClock;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * 서비스를 쓰는 동안에는 로그인이 시간 때문에 끊기지 않게, 오래된 토큰을 새것으로 바꿔 주는지 확인한다.
 * 토큰의 시각은 실제 시각으로 찍히므로, 확인하는 쪽(AuthService)의 시계를 앞으로 돌려 시간이 지난 것처럼 한다.
 */
class AuthServiceRenewalTest {

    private static final Long USER_ID = 7L;
    private static final String SECRET = "dGVzdC1vbmx5LXNlY3JldC1rZXktZm9yLWF1dGgtc2VydmljZQ==";
    private static final Duration WEEK = Duration.ofDays(7);

    private final MutableClock clock = new MutableClock(Instant.now());
    private final ExtendableStore sessionStore = new ExtendableStore();

    /** 살아 있는 세션만 늘려 주고, 늘린 기록을 남기는 저장소 */
    private static class ExtendableStore extends InMemoryLoginSessionStore {
        final List<Duration> extendedBy = new ArrayList<>();

        @Override
        public synchronized boolean extend(Long userId, String sessionId, Duration timeToLive) {
            if (!exists(userId, sessionId)) {
                return false;
            }
            extendedBy.add(timeToLive);
            return true;
        }
    }

    private TokenProvider tokenProvider(Duration lifetime) {
        return new JwtTokenProvider(new JwtProperties(SECRET, lifetime.toMillis()));
    }

    private AuthService authService(Duration lifetime, LoginSessionStore store) {
        return new AuthService(tokenProvider(lifetime), store, lifetime,
                mock(ApplicationEventPublisher.class), mock(VisitRecorder.class), clock);
    }

    @Test
    void 방금_받은_토큰은_바꾸지_않는다() {
        AuthService authService = authService(WEEK, sessionStore);
        String token = authService.createUserToken(USER_ID);

        clock.advance(Duration.ofHours(23));

        assertThat(authService.renewIfDue(token)).isEmpty();
        assertThat(sessionStore.extendedBy).isEmpty();
    }

    @Test
    void 받은_지_하루가_지난_토큰은_같은_세션의_새_토큰으로_바꾸고_세션_기간도_다시_잡는다() {
        AuthService authService = authService(WEEK, sessionStore);
        String token = authService.createUserToken(USER_ID);
        Map<String, Object> before = tokenProvider(WEEK).getPayload(token);

        clock.advance(Duration.ofDays(1));
        Optional<String> renewed = authService.renewIfDue(token);

        assertThat(renewed).isPresent();
        Map<String, Object> after = tokenProvider(WEEK).getPayload(renewed.get());
        assertThat(after.get("sid")).isEqualTo(before.get("sid"));
        assertThat(((Number) after.get("sub")).longValue()).isEqualTo(USER_ID);
        assertThat(sessionStore.extendedBy).containsExactly(WEEK);
        assertThat(authService.findSession(renewed.get()).userId()).isEqualTo(USER_ID);
        // 로그인이 하나 더 생기는 것이 아니다.
        assertThat(sessionStore.sessionsOf(USER_ID)).hasSize(1);
    }

    @Test
    void 유효_기간이_짧으면_절반이_지났을_때_바꾼다() {
        Duration hour = Duration.ofHours(1);
        AuthService authService = authService(hour, sessionStore);
        String token = authService.createUserToken(USER_ID);

        clock.advance(Duration.ofMinutes(29));
        assertThat(authService.renewIfDue(token)).isEmpty();

        clock.advance(Duration.ofMinutes(1));
        assertThat(authService.renewIfDue(token)).isPresent();
        assertThat(sessionStore.extendedBy).containsExactly(hour);
    }

    @Test
    void 로그아웃한_세션은_토큰이_오래돼도_되살리지_않는다() {
        AuthService authService = authService(WEEK, sessionStore);
        String token = authService.createUserToken(USER_ID);
        authService.logout(token);

        clock.advance(Duration.ofDays(2));

        assertThat(authService.renewIfDue(token)).isEmpty();
        assertThat(sessionStore.sessionsOf(USER_ID)).isEmpty();
    }

    @Test
    void 비밀번호를_바꿔_끊긴_다른_기기의_토큰도_되살리지_않는다() {
        AuthService authService = authService(WEEK, sessionStore);
        String here = authService.createUserToken(USER_ID);
        String other = authService.createUserToken(USER_ID);
        authService.expireOtherSessions(USER_ID, here);

        clock.advance(Duration.ofDays(2));

        assertThat(authService.renewIfDue(other)).isEmpty();
        assertThat(authService.renewIfDue(here)).isPresent();
    }

    @Test
    void 틀린_토큰이나_세션_번호가_없는_토큰은_바꾸지_않는다() {
        AuthService authService = authService(WEEK, sessionStore);
        String withoutSession = tokenProvider(WEEK).createToken(Map.of("sub", USER_ID));
        clock.advance(Duration.ofDays(2));

        assertThat(authService.renewIfDue(null)).isEmpty();
        assertThat(authService.renewIfDue(" ")).isEmpty();
        assertThat(authService.renewIfDue("not-a-token")).isEmpty();
        assertThat(authService.renewIfDue(withoutSession)).isEmpty();
        assertThat(sessionStore.extendedBy).isEmpty();
    }

    @Test
    void 기간을_늘릴_수_없는_저장소면_바꾸지_않는다() {
        AuthService authService = authService(WEEK, new InMemoryLoginSessionStore());
        String token = authService.createUserToken(USER_ID);

        clock.advance(Duration.ofDays(2));

        assertThat(authService.renewIfDue(token)).isEmpty();
    }
}
