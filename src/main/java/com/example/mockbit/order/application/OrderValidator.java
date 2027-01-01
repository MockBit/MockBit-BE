package com.example.mockbit.order.application;

import com.example.mockbit.account.domain.MarginPolicy;
import com.example.mockbit.account.domain.Position;
import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;

import java.math.BigDecimal;

/**
 * 주문 요청 값 검증.
 */
final class OrderValidator {

    private OrderValidator() {
    }

    static BigDecimal positiveAmount(String value) {
        if (value == null || value.isBlank()) {
            throw new MockBitException(MockbitErrorCode.INVALID_ORDER_VALUE);
        }
        try {
            BigDecimal amount = new BigDecimal(value.trim());
            if (amount.signum() <= 0) {
                throw new MockBitException(MockbitErrorCode.INVALID_ORDER_VALUE);
            }
            return amount;
        } catch (NumberFormatException e) {
            throw new MockBitException(MockbitErrorCode.INVALID_ORDER_VALUE, e);
        }
    }

    static int leverage(int leverage) {
        if (leverage < 1 || leverage > MarginPolicy.MAX_LEVERAGE) {
            throw new MockBitException(MockbitErrorCode.INVALID_ORDER_VALUE);
        }
        return leverage;
    }

    /**
     * 롱/숏만 허용한다. 저장·응답에는 요청으로 받은 표기를 그대로 쓴다.
     */
    static String position(String position) {
        if (!Position.LONG.equalsIgnoreCase(position) && !Position.SHORT.equalsIgnoreCase(position)) {
            throw new MockBitException(MockbitErrorCode.INVALID_ORDER_TYPE);
        }
        return position;
    }

    /**
     * 매수/매도 구분은 호출한 API가 정한다. 요청 값이 있으면 API와 일치해야 하고, 없으면 API의 구분을 쓴다.
     */
    static String side(String requested, String expected) {
        if (requested == null || requested.isBlank()) {
            return expected;
        }
        if (!expected.equalsIgnoreCase(requested)) {
            throw new MockBitException(MockbitErrorCode.INVALID_ORDER_TYPE);
        }
        return requested;
    }
}
