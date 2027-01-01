package com.example.mockbit.order.application.response;

import com.example.mockbit.order.domain.Order;

public record BuyLimitOrderAppResponse(
        String id,
        String symbol,
        String price,
        Long userId,
        String orderedAt,
        String marketPrice,
        String orderPrice,
        int leverage,
        String position,
        String sellOrBuy
) {

    public static BuyLimitOrderAppResponse of(Order order) {
        return new BuyLimitOrderAppResponse(
                order.getId(),
                order.getMarket().symbol(),
                order.getPrice(),
                order.getUserId(),
                order.getOrderedAt(),
                order.getMarketPrice(),
                order.getOrderPrice(),
                order.getLeverage(),
                order.getPosition(),
                order.getSellOrBuy()
        );
    }
}
