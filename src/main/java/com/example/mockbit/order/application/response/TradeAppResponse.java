package com.example.mockbit.order.application.response;

import com.example.mockbit.order.domain.Order;
import com.example.mockbit.order.domain.OrderResult;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * 매매기록 한 건.
 *
 * @param executedAt     체결 시각(UTC, ISO-8601)
 * @param orderType      MARKET, LIMIT, LIQUIDATION, TAKE_PROFIT, STOP_LOSS. 이 값이 생기기 전 기록은 null(강제 청산은 그때도 구분된다)
 * @param symbol         종목 기호 (BTC 등)
 * @param margin         진입: 넣은 증거금 / 매도·청산: 닫은 수량에 묶여 있던 증거금
 * @param leverage       진입일 때만 값이 있다
 * @param realizedProfit 매도·청산일 때만 값이 있다
 */
public record TradeAppResponse(
        Long id,
        String symbol,
        String executedAt,
        String orderType,
        String sellOrBuy,
        String position,
        String price,
        String quantity,
        String margin,
        Integer leverage,
        String realizedProfit
) {

    private static final String LEGACY_LIQUIDATION_POSITION = "NONE";

    public static TradeAppResponse of(OrderResult result) {
        boolean isBuy = Order.BUY.equalsIgnoreCase(result.getSellOrBuy());
        return new TradeAppResponse(
                result.getId(),
                result.getMarket().symbol(),
                result.getCreatedAt() != null ? result.getCreatedAt().toString() : result.getOrderedAt(),
                orderTypeOf(result),
                upper(result.getSellOrBuy()),
                upper(result.getPosition()),
                result.getPrice(),
                result.getQuantity() == null ? null : result.getQuantity().toPlainString(),
                whole(marginOf(result, isBuy)),
                isBuy ? result.getLeverage() : null,
                whole(result.getRealizedProfit())
        );
    }

    /** 주문 유형이 기록되기 전에도 강제 청산은 포지션을 NONE으로 남겼으므로 그것으로 구분한다. */
    private static String orderTypeOf(OrderResult result) {
        if (result.getOrderType() != null) {
            return result.getOrderType();
        }
        boolean isLegacyLiquidation = LEGACY_LIQUIDATION_POSITION.equalsIgnoreCase(result.getPosition())
                && Order.SELL.equalsIgnoreCase(result.getSellOrBuy());
        return isLegacyLiquidation ? OrderResult.LIQUIDATION : null;
    }

    /** 증거금이 따로 기록되지 않은 예전 진입 기록은 주문 금액이 곧 증거금이다. */
    private static BigDecimal marginOf(OrderResult result, boolean isBuy) {
        if (result.getMargin() != null || !isBuy) {
            return result.getMargin();
        }
        try {
            return new BigDecimal(result.getOrderPrice());
        } catch (NumberFormatException | NullPointerException e) {
            return null;
        }
    }

    private static String whole(BigDecimal value) {
        return value == null ? null : value.setScale(0, RoundingMode.HALF_UP).toPlainString();
    }

    private static String upper(String value) {
        return value == null ? null : value.toUpperCase();
    }
}
