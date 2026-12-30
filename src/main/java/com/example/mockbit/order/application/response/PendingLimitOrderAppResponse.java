package com.example.mockbit.order.application.response;

import com.example.mockbit.order.domain.Order;

/**
 * 미체결 지정가 주문 한 건.
 *
 * @param orderPrice 매수: 증거금 / 매도: 수량 × 주문 가격
 * @param btcAmount  매도 수량. 매수 주문이면 null
 */
public record PendingLimitOrderAppResponse(
        String id,
        String price,
        Long userId,
        String orderedAt,
        String btcPrice,
        String orderPrice,
        int leverage,
        String position,
        String sellOrBuy,
        String btcAmount
) {

    public static PendingLimitOrderAppResponse of(Order order) {
        return new PendingLimitOrderAppResponse(
                order.getId(),
                order.getPrice(),
                order.getUserId(),
                order.getOrderedAt(),
                order.getBtcPrice(),
                order.getOrderPrice(),
                order.getLeverage(),
                order.getPosition(),
                order.getSellOrBuy(),
                order.isSell() ? order.getBtcAmount() : null
        );
    }
}
