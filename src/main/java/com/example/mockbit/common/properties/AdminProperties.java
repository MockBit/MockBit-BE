package com.example.mockbit.common.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 서버가 뜰 때 준비해 둘 관리자 계정. 아이디와 비밀번호를 모두 적었을 때만 쓴다.
 * 환경 변수로는 MOCKBIT_ADMIN_USERID, MOCKBIT_ADMIN_PASSWORD, MOCKBIT_ADMIN_NICKNAME이다.
 *
 * @param nickname 비워 두면 '관리자'
 */
@ConfigurationProperties("mockbit.admin")
public record AdminProperties(
        String userid,
        String password,
        String nickname
) {
    public boolean isConfigured() {
        return userid != null && !userid.isBlank() && password != null && !password.isBlank();
    }
}
