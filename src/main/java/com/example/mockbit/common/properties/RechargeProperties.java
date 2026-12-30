package com.example.mockbit.common.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.math.BigDecimal;

/**
 * 광고 시청 충전 설정. 설정 파일에 값이 없으면 기본값을 쓴다.
 *
 * @param amount     한 번에 충전되는 원화
 * @param dailyLimit 하루(한국 시간 0시 기준) 충전 가능 횟수
 */
@ConfigurationProperties("recharge")
public record RechargeProperties(
        @DefaultValue("1000000") BigDecimal amount,
        @DefaultValue("5") int dailyLimit
) {
}
