package com.example.mockbit.market.infrastructure.upbit;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 시세 공급처가 업비트일 때만 만드는 빈에 붙인다. 설정이 없으면 업비트다.
 * <p>
 * 다른 공급처를 붙일 때는 그쪽 구현(실시간 시세를 MarketDataPublisher에 넘기는 연결, CandleSource)을 만들고
 * mockbit.market-data.source 값을 바꾼다.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@ConditionalOnProperty(name = "mockbit.market-data.source", havingValue = "upbit", matchIfMissing = true)
@interface UpbitSource {
}
