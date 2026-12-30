package com.example.mockbit.account.application.response;

import com.example.mockbit.account.domain.Btc;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * 보유 포지션 한눈에 보기. 포지션이 없으면 position은 NONE이고 가격 값은 null이다.
 *
 * @param sellableBtc 판매 가능 수량 = 보유 수량 - 미체결 지정가 매도 수량
 * @param leverage    실효 레버리지 = 진입 금액 / 증거금
 * @param margin      포지션에 묶인 증거금(원)
 */
public record PositionAppResponse(
        String position,
        String btcAmount,
        String sellableBtc,
        String avgEntryPrice,
        String leverage,
        String margin,
        String liquidationPrice,
        String takeProfitPrice,
        String stopLossPrice
) {

    public static PositionAppResponse of(Btc btc, BigDecimal sellableBtc) {
        boolean open = btc.hasPosition();
        return new PositionAppResponse(
                btc.getPosition(),
                btc.getBtcBalance().toPlainString(),
                sellableBtc.setScale(8, RoundingMode.HALF_UP).toPlainString(),
                open ? price(btc.getAvgEntryPrice()) : null,
                open ? btc.getAvgLeverage().setScale(2, RoundingMode.HALF_UP).toPlainString() : null,
                btc.heldMargin().setScale(0, RoundingMode.HALF_UP).toPlainString(),
                price(btc.getLiquidationPrice()),
                price(btc.getTakeProfitPrice()),
                price(btc.getStopLossPrice())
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
