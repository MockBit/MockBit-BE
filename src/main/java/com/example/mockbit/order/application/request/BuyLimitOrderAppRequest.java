package com.example.mockbit.order.application.request;

import com.example.mockbit.account.domain.MarginPolicy;
import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import lombok.Builder;

/**
 * @param symbol     종목 기호. 없으면 기본 종목(BTC)
 * @param price      주문 가격
 * @param orderPrice 증거금
 */
@Builder
public record BuyLimitOrderAppRequest(
        String symbol,
        String price,
        String orderPrice,
        int leverage,
        String position,
        String sellOrBuy
) {
    public BuyLimitOrderAppRequest {
        if (Integer.parseInt(orderPrice) < MarginPolicy.MIN_ORDER_PRICE.intValue()) {
            throw new MockBitException(MockbitErrorCode.REQUEST_LIMIT);
        }
    }
}
