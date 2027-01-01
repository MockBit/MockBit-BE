package com.example.mockbit.account.application.response;

import com.example.mockbit.account.domain.Position;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * 보유 포지션 한눈에 보기. 포지션이 없으면 position은 NONE이고 가격 값은 null이다.
 *
 * @param symbol           종목 기호 (BTC 등)
 * @param position         방향. LONG, SHORT, NONE
 * @param quantity         보유 수량
 * @param sellableQuantity 판매 가능 수량 = 보유 수량 - 미체결 지정가 매도 수량
 * @param leverage         실효 레버리지 = 진입 금액 / 증거금
 * @param margin           포지션에 묶인 증거금
 */
public record PositionAppResponse(
        String symbol,
        String position,
        String quantity,
        String sellableQuantity,
        String avgEntryPrice,
        String leverage,
        String margin,
        String liquidationPrice,
        String takeProfitPrice,
        String stopLossPrice
) {

    public static PositionAppResponse of(Position position, BigDecimal sellableQuantity) {
        boolean open = position.hasPosition();
        return new PositionAppResponse(
                position.getMarket().symbol(),
                position.getSide(),
                position.getQuantity().toPlainString(),
                sellableQuantity.setScale(8, RoundingMode.HALF_UP).toPlainString(),
                open ? price(position.getAvgEntryPrice()) : null,
                open ? position.getAvgLeverage().setScale(2, RoundingMode.HALF_UP).toPlainString() : null,
                position.heldMargin().setScale(0, RoundingMode.HALF_UP).toPlainString(),
                price(position.getLiquidationPrice()),
                price(position.getTakeProfitPrice()),
                price(position.getStopLossPrice())
        );
    }

    private static String price(BigDecimal value) {
        if (value == null) {
            return null;
        }
        BigDecimal stripped = value.stripTrailingZeros();
        return (stripped.scale() < 0 ? stripped.setScale(0) : stripped).toPlainString();
    }
}
