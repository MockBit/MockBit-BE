package com.example.mockbit.common.auth;

import com.example.mockbit.common.auth.application.AuthService;
import com.example.mockbit.common.auth.application.LoginSession;
import com.example.mockbit.common.auth.application.LoginSessionStore;
import com.example.mockbit.common.auth.application.LoginSessionsExpiredEvent;
import com.example.mockbit.common.auth.application.VisitRecorder;
import com.example.mockbit.common.auth.infrastructure.JwtTokenProvider;
import com.example.mockbit.common.exception.AuthenticationException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.common.properties.JwtProperties;
import com.example.mockbit.support.InMemoryLoginSessionStore;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.mock.web.MockHttpServletRequest;

import java.time.Duration;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class AuthServiceTest {

    private static final Long USER_ID = 7L;
    private static final Long OTHER_USER_ID = 8L;
    private static final String SECRET = "dGVzdC1vbmx5LXNlY3JldC1rZXktZm9yLWF1dGgtc2VydmljZQ==";
    private static final Duration LIFETIME = Duration.ofDays(7);

    private final TokenProvider tokenProvider = new JwtTokenProvider(new JwtProperties(SECRET, LIFETIME.toMillis()));
    private final InMemoryLoginSessionStore sessionStore = new InMemoryLoginSessionStore();
    private ApplicationEventPublisher eventPublisher;
    private VisitRecorder visitRecorder;
    private AuthService authService;

    @BeforeEach
    void setUp() {
        eventPublisher = mock(ApplicationEventPublisher.class);
        visitRecorder = mock(VisitRecorder.class);
        authService = new AuthService(tokenProvider, sessionStore, LIFETIME, eventPublisher, visitRecorder);
    }

    private String sessionIdOf(String token) {
        return (String) tokenProvider.getPayload(token).get("sid");
    }

    private LoginSessionsExpiredEvent publishedEvent() {
        ArgumentCaptor<LoginSessionsExpiredEvent> event = ArgumentCaptor.forClass(LoginSessionsExpiredEvent.class);
        verify(eventPublisher).publishEvent(event.capture());
        return event.getValue();
    }

    @Test
    void 로그인하면_세션을_기억하고_사용자와_세션_번호가_담긴_토큰을_준다() {
        String token = authService.createUserToken(USER_ID);

        Map<String, Object> payload = tokenProvider.getPayload(token);
        assertThat(((Number) payload.get("sub")).longValue()).isEqualTo(USER_ID);
        assertThat(sessionIdOf(token)).matches("[0-9a-f]{32}");
        assertThat(sessionStore.sessionsOf(USER_ID)).containsExactly(sessionIdOf(token));
        verifyNoInteractions(eventPublisher);
    }

    @Test
    void 세션은_토큰의_유효_기간만큼_기억하게_한다() {
        LoginSessionStore store = mock(LoginSessionStore.class);
        when(store.save(any(), anyString(), any())).thenReturn(Set.of());
        AuthService service = new AuthService(tokenProvider, store, LIFETIME, eventPublisher, visitRecorder);

        String token = service.createUserToken(USER_ID);

        verify(store).save(USER_ID, sessionIdOf(token), LIFETIME);
    }

    @Test
    void 같은_사용자가_다시_로그인해도_앞선_로그인은_그대로_살아_있다() {
        String phone = authService.createUserToken(USER_ID);
        String laptop = authService.createUserToken(USER_ID);

        assertThat(sessionIdOf(phone)).isNotEqualTo(sessionIdOf(laptop));
        assertThat(authService.findSession(phone)).isEqualTo(new LoginSession(USER_ID, sessionIdOf(phone)));
        assertThat(authService.findSession(laptop)).isEqualTo(new LoginSession(USER_ID, sessionIdOf(laptop)));
        assertThat(authService.findUserIdByJWT(phone)).isEqualTo(USER_ID);
    }

    @Test
    void 기기_수_한도를_넘어_밀려난_로그인은_끊겼다고_알린다() {
        LoginSessionStore store = mock(LoginSessionStore.class);
        when(store.save(eq(USER_ID), anyString(), any())).thenReturn(Set.of("oldest"));
        AuthService service = new AuthService(tokenProvider, store, LIFETIME, eventPublisher, visitRecorder);

        service.createUserToken(USER_ID);

        assertThat(publishedEvent()).isEqualTo(new LoginSessionsExpiredEvent(USER_ID, Set.of("oldest")));
    }

    @Test
    void 로그인이_확인된_요청마다_방문을_적는다() {
        String token = authService.createUserToken(USER_ID);

        authService.findSession(token);
        authService.findUserIdByJWT(token);

        verify(visitRecorder, times(2)).recordVisit(USER_ID);
    }

    @Test
    void 토큰이_없거나_틀렸으면_유효하지_않은_토큰이라고_답한다() {
        for (String token : new String[]{null, "", "  ", "broken", "a.b.c"}) {
            assertThatThrownBy(() -> authService.findSession(token))
                    .isInstanceOf(AuthenticationException.class)
                    .extracting("errorCode").isEqualTo(MockbitErrorCode.TOKEN_NOT_VALID);
        }
        verifyNoInteractions(visitRecorder);
    }

    @Test
    void 다른_열쇠로_서명한_토큰은_받지_않는다() {
        TokenProvider attacker = new JwtTokenProvider(
                new JwtProperties("YW5vdGhlci1zZWNyZXQta2V5LW5vdC10aGUtc2VydmVycw==", LIFETIME.toMillis()));
        String real = authService.createUserToken(USER_ID);
        String forged = attacker.createToken(Map.of("sub", USER_ID, "sid", sessionIdOf(real)));

        assertThatThrownBy(() -> authService.findSession(forged))
                .extracting("errorCode").isEqualTo(MockbitErrorCode.TOKEN_NOT_VALID);
    }

    @Test
    void 유효_기간이_지난_토큰은_세션이_남아_있어도_받지_않는다() {
        TokenProvider alreadyExpired = new JwtTokenProvider(new JwtProperties(SECRET, -60_000L));
        sessionStore.save(USER_ID, "session-a", LIFETIME);
        String token = alreadyExpired.createToken(Map.of("sub", USER_ID, "sid", "session-a"));

        assertThatThrownBy(() -> authService.findSession(token))
                .extracting("errorCode").isEqualTo(MockbitErrorCode.TOKEN_NOT_VALID);
    }

    @Test
    void 사용자_번호가_없는_토큰은_받지_않는다() {
        String token = tokenProvider.createToken(Map.of("sid", "session-a"));

        assertThatThrownBy(() -> authService.findSession(token))
                .extracting("errorCode").isEqualTo(MockbitErrorCode.TOKEN_NOT_VALID);
    }

    @Test
    void 서명이_맞아도_서버가_기억하지_않는_세션이면_로그인이_만료됐다고_답한다() {
        String unknownSession = tokenProvider.createToken(Map.of("sub", USER_ID, "sid", "never-saved"));

        assertThatThrownBy(() -> authService.findSession(unknownSession))
                .isInstanceOf(AuthenticationException.class)
                .extracting("errorCode").isEqualTo(MockbitErrorCode.LOGIN_SESSION_EXPIRED);
        assertThatThrownBy(() -> authService.findUserIdByJWT(unknownSession))
                .extracting("errorCode").isEqualTo(MockbitErrorCode.LOGIN_SESSION_EXPIRED);
        verifyNoInteractions(visitRecorder);
    }

    @Test
    void 세션_번호가_없는_예전_토큰은_로그인이_만료됐다고_답한다() {
        String withoutSession = tokenProvider.createToken(Map.of("sub", USER_ID));
        String blankSession = tokenProvider.createToken(Map.of("sub", USER_ID, "sid", " "));

        assertThatThrownBy(() -> authService.findSession(withoutSession))
                .extracting("errorCode").isEqualTo(MockbitErrorCode.LOGIN_SESSION_EXPIRED);
        assertThatThrownBy(() -> authService.findSession(blankSession))
                .extracting("errorCode").isEqualTo(MockbitErrorCode.LOGIN_SESSION_EXPIRED);
    }

    @Test
    void 다른_사용자의_세션_번호를_붙인_토큰으로는_로그인되지_않는다() {
        String others = authService.createUserToken(OTHER_USER_ID);
        String mixed = tokenProvider.createToken(Map.of("sub", USER_ID, "sid", sessionIdOf(others)));

        assertThatThrownBy(() -> authService.findSession(mixed))
                .extracting("errorCode").isEqualTo(MockbitErrorCode.LOGIN_SESSION_EXPIRED);
    }

    @Test
    void 로그아웃하면_그_토큰만_쓸_수_없게_되고_끊긴_세션을_알린다() {
        String phone = authService.createUserToken(USER_ID);
        String laptop = authService.createUserToken(USER_ID);

        authService.logout(phone);

        assertThatThrownBy(() -> authService.findSession(phone))
                .extracting("errorCode").isEqualTo(MockbitErrorCode.LOGIN_SESSION_EXPIRED);
        assertThat(authService.findSession(laptop).userId()).isEqualTo(USER_ID);
        assertThat(publishedEvent()).isEqualTo(new LoginSessionsExpiredEvent(USER_ID, Set.of(sessionIdOf(phone))));
    }

    @Test
    void 이미_로그아웃한_토큰으로_또_로그아웃해도_다시_알리지_않는다() {
        String token = authService.createUserToken(USER_ID);

        authService.logout(token);
        authService.logout(token);

        verify(eventPublisher, times(1)).publishEvent(any(LoginSessionsExpiredEvent.class));
    }

    @Test
    void 토큰이_없거나_틀린_로그아웃은_조용히_지나간다() {
        String alive = authService.createUserToken(USER_ID);
        String withoutSession = tokenProvider.createToken(Map.of("sub", USER_ID));

        for (String token : new String[]{null, "", "broken", withoutSession}) {
            assertThatCode(() -> authService.logout(token)).doesNotThrowAnyException();
        }

        assertThat(authService.findSession(alive).userId()).isEqualTo(USER_ID);
        verifyNoInteractions(eventPublisher);
    }

    @Test
    void 다른_로그인을_끊으면_지금_쓰는_로그인만_남는다() {
        String phone = authService.createUserToken(USER_ID);
        String laptop = authService.createUserToken(USER_ID);
        String current = authService.createUserToken(USER_ID);
        String someoneElse = authService.createUserToken(OTHER_USER_ID);

        authService.expireOtherSessions(USER_ID, current);

        assertThat(authService.findSession(current).sessionId()).isEqualTo(sessionIdOf(current));
        assertThatThrownBy(() -> authService.findSession(phone))
                .extracting("errorCode").isEqualTo(MockbitErrorCode.LOGIN_SESSION_EXPIRED);
        assertThatThrownBy(() -> authService.findSession(laptop))
                .extracting("errorCode").isEqualTo(MockbitErrorCode.LOGIN_SESSION_EXPIRED);
        assertThat(authService.findSession(someoneElse).userId()).isEqualTo(OTHER_USER_ID);
        assertThat(publishedEvent())
                .isEqualTo(new LoginSessionsExpiredEvent(USER_ID, Set.of(sessionIdOf(phone), sessionIdOf(laptop))));
    }

    @Test
    void 끊을_다른_로그인이_없으면_아무것도_알리지_않는다() {
        String current = authService.createUserToken(USER_ID);

        authService.expireOtherSessions(USER_ID, current);

        assertThat(authService.findSession(current).userId()).isEqualTo(USER_ID);
        verifyNoInteractions(eventPublisher);
    }

    @Test
    void 남길_로그인을_알_수_없으면_그_사용자의_로그인을_모두_끊는다() {
        for (String unusable : new String[]{null, "broken"}) {
            String token = authService.createUserToken(USER_ID);

            authService.expireOtherSessions(USER_ID, unusable);

            assertThatThrownBy(() -> authService.findSession(token))
                    .extracting("errorCode").isEqualTo(MockbitErrorCode.LOGIN_SESSION_EXPIRED);
        }
        assertThat(sessionStore.sessionsOf(USER_ID)).isEmpty();
    }

    @Test
    void 다른_사용자의_토큰을_내밀면_남기는_로그인_없이_모두_끊고_그_사용자의_로그인은_건드리지_않는다() {
        String mine = authService.createUserToken(USER_ID);
        String others = authService.createUserToken(OTHER_USER_ID);

        authService.expireOtherSessions(USER_ID, others);

        assertThatThrownBy(() -> authService.findSession(mine))
                .extracting("errorCode").isEqualTo(MockbitErrorCode.LOGIN_SESSION_EXPIRED);
        assertThat(authService.findSession(others).userId()).isEqualTo(OTHER_USER_ID);
        assertThat(publishedEvent()).isEqualTo(new LoginSessionsExpiredEvent(USER_ID, Set.of(sessionIdOf(mine))));
    }

    @Test
    void 모든_로그인을_끊으면_그_사용자의_토큰은_하나도_쓸_수_없다() {
        String phone = authService.createUserToken(USER_ID);
        String laptop = authService.createUserToken(USER_ID);
        String someoneElse = authService.createUserToken(OTHER_USER_ID);

        authService.expireAllSessions(USER_ID);

        assertThatThrownBy(() -> authService.findSession(phone))
                .extracting("errorCode").isEqualTo(MockbitErrorCode.LOGIN_SESSION_EXPIRED);
        assertThatThrownBy(() -> authService.findSession(laptop))
                .extracting("errorCode").isEqualTo(MockbitErrorCode.LOGIN_SESSION_EXPIRED);
        assertThat(authService.findSession(someoneElse).userId()).isEqualTo(OTHER_USER_ID);
        assertThat(publishedEvent())
                .isEqualTo(new LoginSessionsExpiredEvent(USER_ID, Set.of(sessionIdOf(phone), sessionIdOf(laptop))));
    }

    @Test
    void 로그인한_적이_없는_사용자의_로그인을_모두_끊어도_아무것도_알리지_않는다() {
        authService.expireAllSessions(USER_ID);

        verifyNoInteractions(eventPublisher);
    }

    @Test
    void 쿠키에서_로그인_토큰을_꺼내고_없으면_없다고_답한다() {
        MockHttpServletRequest withToken = new MockHttpServletRequest();
        withToken.setCookies(new Cookie("theme", "dark"), new Cookie(authService.getTokenName(), "token-value"));
        MockHttpServletRequest withOtherCookie = new MockHttpServletRequest();
        withOtherCookie.setCookies(new Cookie("theme", "dark"));

        assertThat(authService.getTokenName()).isEqualTo("accessToken");
        assertThat(authService.getTokenFromCookie(withToken)).isEqualTo("token-value");
        assertThatThrownBy(() -> authService.getTokenFromCookie(withOtherCookie))
                .extracting("errorCode").isEqualTo(MockbitErrorCode.TOKEN_NOT_FOUND);
        assertThatThrownBy(() -> authService.getTokenFromCookie(new MockHttpServletRequest()))
                .extracting("errorCode").isEqualTo(MockbitErrorCode.TOKEN_NOT_FOUND);
    }
}
