package com.example.mockbit.order.application.response;

import com.example.mockbit.order.domain.Order;

/**
 * 미체결 지정가 주문 한 건.
 *
 * @param orderPrice 매수: 증거금 / 매도: 수량 × 주문 가격
 * @param quantity  매도 수량. 매수 주문이면 null
 */
public record PendingLimitOrderAppResponse(
        String id,
        String symbol,
        String price,
        Long userId,
        String orderedAt,
        String marketPrice,
        String orderPrice,
        int leverage,
        String position,
        String sellOrBuy,
        String quantity
) {

    public static PendingLimitOrderAppResponse of(Order order) {
        return new PendingLimitOrderAppResponse(
                order.getId(),
                order.getMarket().symbol(),
                order.getPrice(),
                order.getUserId(),
                order.getOrderedAt(),
                order.getMarketPrice(),
                order.getOrderPrice(),
                order.getLeverage(),
                order.getPosition(),
                order.getSellOrBuy(),
                order.isSell() ? order.getQuantity() : null
        );
    }
}
