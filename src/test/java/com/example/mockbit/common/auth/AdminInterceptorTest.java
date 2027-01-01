package com.example.mockbit.common.auth;

import com.example.mockbit.common.auth.application.AdminChecker;
import com.example.mockbit.common.auth.application.AuthService;
import com.example.mockbit.common.auth.infrastructure.AdminInterceptor;
import com.example.mockbit.common.auth.infrastructure.AuthenticationExtractor;
import com.example.mockbit.common.exception.AuthenticationException;
import com.example.mockbit.common.exception.ForbiddenException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class AdminInterceptorTest {

    private static final Long ADMIN_ID = 1L;
    private static final Long USER_ID = 2L;

    private AuthService authService;
    private AdminChecker adminChecker;
    private ObjectProvider<AdminChecker> adminCheckerProvider;
    private AdminInterceptor interceptor;
    private final MockHttpServletResponse response = new MockHttpServletResponse();

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        authService = mock(AuthService.class);
        adminChecker = mock(AdminChecker.class);
        adminCheckerProvider = mock(ObjectProvider.class);
        when(authService.getTokenName()).thenReturn("accessToken");
        when(authService.findUserIdByJWT("admin-token")).thenReturn(ADMIN_ID);
        when(authService.findUserIdByJWT("user-token")).thenReturn(USER_ID);
        when(adminCheckerProvider.getIfAvailable()).thenReturn(adminChecker);
        when(adminChecker.isAdmin(ADMIN_ID)).thenReturn(true);
        interceptor = new AdminInterceptor(authService, new AuthenticationExtractor(), adminCheckerProvider);
    }

    private MockHttpServletRequest requestWith(String token) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/admin/reports");
        if (token != null) {
            request.setCookies(new Cookie("accessToken", token));
        }
        return request;
    }

    @Test
    void 관리자의_요청은_통과시키고_사용자_번호를_요청에_적는다() {
        MockHttpServletRequest request = requestWith("admin-token");

        assertThat(interceptor.preHandle(request, response, new Object())).isTrue();
        assertThat(request.getAttribute(AdminInterceptor.LOGIN_MEMBER_REQUEST)).isEqualTo(ADMIN_ID);
    }

    @Test
    void 로그인했지만_관리자가_아니면_권한이_없다고_답한다() {
        MockHttpServletRequest request = requestWith("user-token");

        assertThatThrownBy(() -> interceptor.preHandle(request, response, new Object()))
                .isInstanceOf(ForbiddenException.class)
                .hasMessage("관리자만 사용할 수 있습니다.")
                .extracting("errorCode").isEqualTo(MockbitErrorCode.ADMIN_ONLY);
        assertThat(request.getAttribute(AdminInterceptor.LOGIN_MEMBER_REQUEST)).isNull();
    }

    @Test
    void 관리자인지는_요청마다_다시_확인해서_권한을_거두면_곧바로_막힌다() {
        assertThat(interceptor.preHandle(requestWith("admin-token"), response, new Object())).isTrue();

        when(adminChecker.isAdmin(ADMIN_ID)).thenReturn(false);

        assertThatThrownBy(() -> interceptor.preHandle(requestWith("admin-token"), response, new Object()))
                .isInstanceOf(ForbiddenException.class);
    }

    @Test
    void 로그인하지_않았으면_관리자인지_보기_전에_인증_오류로_답한다() {
        assertThatThrownBy(() -> interceptor.preHandle(requestWith(null), response, new Object()))
                .isInstanceOf(AuthenticationException.class)
                .extracting("errorCode").isEqualTo(MockbitErrorCode.TOKEN_NOT_FOUND);

        verifyNoInteractions(adminChecker);
    }

    @Test
    void 끊긴_로그인의_토큰이면_로그인이_만료됐다고_답한다() {
        when(authService.findUserIdByJWT("expired"))
                .thenThrow(new AuthenticationException(MockbitErrorCode.LOGIN_SESSION_EXPIRED));

        assertThatThrownBy(() -> interceptor.preHandle(requestWith("expired"), response, new Object()))
                .isInstanceOf(AuthenticationException.class)
                .extracting("errorCode").isEqualTo(MockbitErrorCode.LOGIN_SESSION_EXPIRED);

        verifyNoInteractions(adminChecker);
    }

    @Test
    void 관리자를_확인할_곳이_없으면_아무도_통과시키지_않는다() {
        when(adminCheckerProvider.getIfAvailable()).thenReturn(null);

        assertThatThrownBy(() -> interceptor.preHandle(requestWith("admin-token"), response, new Object()))
                .isInstanceOf(ForbiddenException.class)
                .extracting("errorCode").isEqualTo(MockbitErrorCode.ADMIN_ONLY);
    }

    @Test
    void 미리_보내는_OPTIONS_요청은_토큰을_보지_않고_통과시킨다() {
        MockHttpServletRequest preflight = new MockHttpServletRequest("OPTIONS", "/api/admin/reports");

        assertThat(interceptor.preHandle(preflight, response, new Object())).isTrue();
        verify(authService, never()).findUserIdByJWT(any());
        verifyNoInteractions(adminChecker);
    }
}
