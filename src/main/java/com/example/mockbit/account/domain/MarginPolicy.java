package com.example.mockbit.account.domain;

import java.math.BigDecimal;

/**
 * 증거금 규칙. 수수료는 없다.
 */
public final class MarginPolicy {

    /** 유지 증거금률. 평가 손익을 반영한 증거금이 진입 금액의 이 비율 아래로 내려가면 강제 청산한다. */
    public static final BigDecimal MAINTENANCE_MARGIN_RATE = new BigDecimal("0.004");
    public static final int MAX_LEVERAGE = 100;
    public static final BigDecimal MIN_ORDER_PRICE = new BigDecimal("5000");
    /** 증거금 비율(%)이 이 값 이상이면 화면이 청산 경고를 보여 준다. */
    public static final BigDecimal LIQUIDATION_WARNING_RATIO = new BigDecimal("80");

    private MarginPolicy() {
    }
}
