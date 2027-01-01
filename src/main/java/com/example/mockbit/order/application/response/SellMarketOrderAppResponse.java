package com.example.mockbit.order.application.response;

import com.example.mockbit.order.domain.OrderResult;

public record SellMarketOrderAppResponse(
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

    public static SellMarketOrderAppResponse of(OrderResult orderResult) {
        return new SellMarketOrderAppResponse(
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
