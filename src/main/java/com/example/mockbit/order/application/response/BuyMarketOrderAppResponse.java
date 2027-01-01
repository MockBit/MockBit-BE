package com.example.mockbit.order.application.response;

import com.example.mockbit.order.domain.OrderResult;

public record BuyMarketOrderAppResponse(
        Long id,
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

    public static BuyMarketOrderAppResponse of(OrderResult orderResult) {
        return new BuyMarketOrderAppResponse(
                orderResult.getId(),
                orderResult.getMarket().symbol(),
                orderResult.getPrice(),
                orderResult.getUserId(),
                orderResult.getOrderedAt(),
                orderResult.getPrice(),
                orderResult.getOrderPrice(),
                orderResult.getLeverage(),
                orderResult.getPosition(),
                orderResult.getSellOrBuy()
        );
    }
}
