package com.example.mockbit.common.auth.infrastructure;

import com.example.mockbit.common.auth.application.AdminChecker;
import com.example.mockbit.common.auth.application.AuthService;
import com.example.mockbit.common.exception.ForbiddenException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpMethod;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * 관리자 전용 주소(/api/admin/**)를 지킨다.
 * 로그인하지 않았으면 401, 로그인했지만 관리자가 아니면 403으로 답한다.
 * 관리자인지는 요청마다 다시 확인하므로, 관리자 권한을 거두면 곧바로 막힌다.
 */
@RequiredArgsConstructor
public class AdminInterceptor implements HandlerInterceptor {

    public static final String LOGIN_MEMBER_REQUEST = "loginUserId";

    private final AuthService authService;
    private final AuthenticationExtractor authenticationExtractor;
    private final ObjectProvider<AdminChecker> adminChecker;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        HttpMethod method = HttpMethod.valueOf(request.getMethod());
        if (HttpMethod.OPTIONS.equals(method)) {
            return true;
        }
        String jwt = authenticationExtractor.extract(request, authService.getTokenName());
        Long userId = authService.findUserIdByJWT(jwt);
        AdminChecker checker = adminChecker.getIfAvailable();
        if (checker == null || !checker.isAdmin(userId)) {
            throw new ForbiddenException(MockbitErrorCode.ADMIN_ONLY);
        }
        request.setAttribute(LOGIN_MEMBER_REQUEST, userId);
        return true;
    }
}
