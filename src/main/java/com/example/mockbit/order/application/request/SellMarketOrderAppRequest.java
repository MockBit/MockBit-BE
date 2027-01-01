package com.example.mockbit.order.application.request;

/**
 * @param symbol   종목 기호. 없으면 기본 종목(BTC)
 * @param quantity 매도 수량
 */
public record SellMarketOrderAppRequest(
        String symbol,
        String quantity,
        String position,
        String sellOrBuy
) {
}
