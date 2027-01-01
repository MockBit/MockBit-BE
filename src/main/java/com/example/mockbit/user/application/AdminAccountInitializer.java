package com.example.mockbit.user.application;

import com.example.mockbit.common.properties.AdminProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 설정에 관리자 계정이 적혀 있으면 서버가 뜰 때 그 계정을 준비한다.
 * 없는 아이디면 관리자로 새로 만들고, 이미 있는 아이디면 관리자 권한만 준다(비밀번호는 건드리지 않는다).
 * 설정이 잘못돼 만들지 못해도 서버는 그대로 뜬다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@EnableConfigurationProperties(AdminProperties.class)
public class AdminAccountInitializer implements ApplicationRunner {

    private final AdminProperties properties;
    private final UserService userService;

    @Override
    public void run(ApplicationArguments args) {
        if (!properties.isConfigured()) {
            return;
        }
        try {
            userService.ensureAdmin(properties.userid().strip(), properties.password(), properties.nickname());
        } catch (RuntimeException e) {
            log.error("관리자 계정을 준비하지 못했습니다. - Error: {}", e.getMessage());
        }
    }
}
