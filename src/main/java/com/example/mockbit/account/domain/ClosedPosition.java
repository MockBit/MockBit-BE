package com.example.mockbit.account.domain;

import com.example.mockbit.market.domain.Market;

import java.math.BigDecimal;

/**
 * 포지션을 닫은(매도·강제 청산) 결과.
 *
 * @param market     닫힌 포지션의 종목
 * @param side       닫힌 포지션 방향
 * @param quantity   닫은 수량
 * @param margin     닫은 수량에 묶여 있던 증거금
 * @param settlement 잔고로 돌려주는 금액 (증거금 + 실현 손익, 0 미만이면 0)
 */
public record ClosedPosition(
        Market market,
        String side,
        BigDecimal quantity,
        BigDecimal margin,
        BigDecimal settlement
) {
    /** 실현 손익 = 돌려받는 금액 - 묶여 있던 증거금. 강제 청산이면 -증거금이다. */
    public BigDecimal realizedProfit() {
        return settlement.subtract(margin);
    }
}
