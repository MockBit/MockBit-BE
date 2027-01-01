package com.example.mockbit.common.auth.application;

import com.example.mockbit.common.auth.TokenProvider;
import com.example.mockbit.common.exception.AuthenticationException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * 로그인 토큰과 로그인 세션.
 * <p>
 * 토큰에는 사용자 번호와 세션 번호가 들어 있고, 서버는 살아 있는 세션 번호를 기억한다.
 * 그래서 로그아웃하거나 비밀번호를 바꾸면 이미 내보낸 토큰도 곧바로 쓸 수 없게 된다.
 */
@Slf4j
public class AuthService {

    private static final String TOKEN_NAME = "accessToken";
    private static final String CLAIM_SUB = "sub";
    private static final String CLAIM_SESSION = "sid";
    private static final String CLAIM_ISSUED_AT = "iat";
    /** 유효 기간이 길어도 토큰은 하루에 한 번은 새것으로 바꿔 준다. */
    private static final Duration LONGEST_RENEW_AFTER = Duration.ofDays(1);

    private final TokenProvider tokenProvider;
    private final LoginSessionStore sessionStore;
    private final Duration sessionLifetime;
    private final ApplicationEventPublisher eventPublisher;
    private final VisitRecorder visitRecorder;
    private final Clock clock;

    /**
     * @param sessionLifetime 세션을 기억하는 기간. 토큰의 유효 기간과 같아야 한다.
     * @param visitRecorder   로그인이 확인된 요청마다 방문을 적어 둘 곳
     */
    public AuthService(
            TokenProvider tokenProvider,
            LoginSessionStore sessionStore,
            Duration sessionLifetime,
            ApplicationEventPublisher eventPublisher,
            VisitRecorder visitRecorder
    ) {
        this(tokenProvider, sessionStore, sessionLifetime, eventPublisher, visitRecorder, Clock.systemUTC());
    }

    public AuthService(
            TokenProvider tokenProvider,
            LoginSessionStore sessionStore,
            Duration sessionLifetime,
            ApplicationEventPublisher eventPublisher,
            VisitRecorder visitRecorder,
            Clock clock
    ) {
        this.tokenProvider = tokenProvider;
        this.sessionStore = sessionStore;
        this.sessionLifetime = sessionLifetime;
        this.eventPublisher = eventPublisher;
        this.visitRecorder = visitRecorder;
        this.clock = clock;
    }

    /**
     * 새 로그인 세션을 만들고 그 세션의 토큰을 돌려준다. 다른 기기의 로그인은 그대로 둔다.
     */
    public String createUserToken(Long userId) {
        String sessionId = UUID.randomUUID().toString().replace("-", "");
        Set<String> evicted = sessionStore.save(userId, sessionId, sessionLifetime);
        publishExpired(userId, evicted);
        return tokenProvider.createToken(Map.of(CLAIM_SUB, userId, CLAIM_SESSION, sessionId));
    }

    public Long findUserIdByJWT(String token) {
        return findSession(token).userId();
    }

    /**
     * 토큰이 유효하고 그 세션이 아직 살아 있을 때만 돌려준다.
     */
    public LoginSession findSession(String token) {
        LoginSession session = parse(token);
        if (session.sessionId() == null || !sessionStore.exists(session.userId(), session.sessionId())) {
            throw new AuthenticationException(MockbitErrorCode.LOGIN_SESSION_EXPIRED);
        }
        visitRecorder.recordVisit(session.userId());
        return session;
    }

    /**
     * 받은 지 오래된 토큰이면 같은 세션의 새 토큰으로 바꿔 준다. 세션의 남은 기간도 처음처럼 다시 잡힌다.
     * 서비스를 쓰는 동안에는(화면을 켜 두고 보기만 해도) 시간이 지났다는 이유로 로그인이 끊기지 않게 하려는 것이다.
     * 로그아웃·비밀번호 변경 등으로 끝난 세션은 되살리지 않는다.
     *
     * @return 새 토큰. 아직 바꿀 때가 아니거나 토큰·세션이 유효하지 않으면 비어 있다.
     */
    public Optional<String> renewIfDue(String token) {
        Map<String, Object> payload;
        LoginSession session;
        try {
            payload = payloadOf(token);
            session = sessionOf(payload);
        } catch (AuthenticationException e) {
            return Optional.empty();
        }
        Instant issuedAt = issuedAtOf(payload);
        if (session.sessionId() == null || issuedAt == null
                || Duration.between(issuedAt, clock.instant()).compareTo(renewAfter()) < 0) {
            return Optional.empty();
        }
        if (!sessionStore.extend(session.userId(), session.sessionId(), sessionLifetime)) {
            return Optional.empty();
        }
        return Optional.of(tokenProvider.createToken(
                Map.of(CLAIM_SUB, session.userId(), CLAIM_SESSION, session.sessionId())));
    }

    /** 토큰을 받은 뒤 이만큼 지나면 새것으로 바꿔 준다: 유효 기간의 절반과 하루 중 짧은 쪽 */
    Duration renewAfter() {
        Duration half = sessionLifetime.dividedBy(2);
        return half.compareTo(LONGEST_RENEW_AFTER) < 0 ? half : LONGEST_RENEW_AFTER;
    }

    /**
     * 이 토큰의 세션을 끝낸다. 토큰이 없거나 틀렸으면 아무 일도 하지 않는다.
     */
    public void logout(String token) {
        LoginSession session;
        try {
            session = parse(token);
        } catch (AuthenticationException e) {
            return;
        }
        if (session.sessionId() != null && sessionStore.remove(session.userId(), session.sessionId())) {
            publishExpired(session.userId(), Set.of(session.sessionId()));
        }
    }

    /**
     * 지금 쓰는 토큰의 세션만 남기고 이 사용자의 다른 로그인을 모두 끊는다.
     * 토큰이 이 사용자의 것이 아니면 남기는 세션 없이 모두 끊는다.
     */
    public void expireOtherSessions(Long userId, String currentToken) {
        String sessionIdToKeep = null;
        try {
            LoginSession current = parse(currentToken);
            if (userId.equals(current.userId())) {
                sessionIdToKeep = current.sessionId();
            }
        } catch (AuthenticationException e) {
            // 남길 세션을 알 수 없으면 모두 끊는다.
        }
        publishExpired(userId, sessionStore.removeAllExcept(userId, sessionIdToKeep));
    }

    public void expireAllSessions(Long userId) {
        publishExpired(userId, sessionStore.removeAll(userId));
    }

    /**
     * 서명과 만료 시간만 확인하고 토큰의 내용을 읽는다. 세션이 살아 있는지는 보지 않는다.
     */
    private LoginSession parse(String token) {
        return sessionOf(payloadOf(token));
    }

    private Map<String, Object> payloadOf(String token) {
        if (token == null || token.isBlank() || !tokenProvider.validateToken(token)) {
            throw new AuthenticationException(MockbitErrorCode.TOKEN_NOT_VALID);
        }
        return tokenProvider.getPayload(token);
    }

    /** 토큰을 내보낸 시각. 토큰에는 초 단위 숫자로 들어 있다. */
    private Instant issuedAtOf(Map<String, Object> payload) {
        Object issuedAt = payload.get(CLAIM_ISSUED_AT);
        if (issuedAt instanceof Number seconds) {
            return Instant.ofEpochSecond(seconds.longValue());
        }
        if (issuedAt instanceof Date date) {
            return date.toInstant();
        }
        return null;
    }

    private LoginSession sessionOf(Map<String, Object> payload) {
        if (!(payload.get(CLAIM_SUB) instanceof Number userId)) {
            throw new AuthenticationException(MockbitErrorCode.TOKEN_NOT_VALID);
        }
        String sessionId = payload.get(CLAIM_SESSION) instanceof String value && !value.isBlank() ? value : null;
        return new LoginSession(userId.longValue(), sessionId);
    }

    private void publishExpired(Long userId, Set<String> sessionIds) {
        if (sessionIds == null || sessionIds.isEmpty()) {
            return;
        }
        eventPublisher.publishEvent(new LoginSessionsExpiredEvent(userId, Set.copyOf(sessionIds)));
    }

    public String getTokenFromCookie(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            throw new AuthenticationException(MockbitErrorCode.TOKEN_NOT_FOUND);
        }

        for (Cookie cookie : cookies) {
            if (TOKEN_NAME.equals(cookie.getName())) {
                return cookie.getValue();
            }
        }

        throw new AuthenticationException(MockbitErrorCode.TOKEN_NOT_FOUND);
    }

    public String getTokenName() {
        return TOKEN_NAME;
    }
}
