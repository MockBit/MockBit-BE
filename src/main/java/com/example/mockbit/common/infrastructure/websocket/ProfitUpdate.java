package com.example.mockbit.common.infrastructure.websocket;

import lombok.Data;

import java.math.BigDecimal;

@Data
public class ProfitUpdate {
    public static final String TYPE = "PROFIT";

    private String type = TYPE;       // 알림 메시지(NOTIFICATION)와 구분한다
    private Long userId;
    private String symbol;            // 종목 기호 (BTC 등). 종목마다 따로 보낸다
    private BigDecimal profitAmount;  // 수익 금액
    private BigDecimal profitRate;    // 수익률 (%) = 손익 / 진입 금액
    private BigDecimal roe;           // 증거금 대비 수익률 (%) = 손익 / 증거금
    private String position;          // LONG / SHORT, 포지션이 닫혔으면 NONE
    private BigDecimal quantity;       // 보유 수량
    private BigDecimal avgEntryPrice;    // 평단가
    private BigDecimal liquidationPrice; // 청산가 (없으면 null)
    private BigDecimal marginRatio;      // 증거금 비율 (%). 100이면 강제 청산
    private BigDecimal takeProfitPrice;  // 익절가 (없으면 null)
    private BigDecimal stopLossPrice;    // 손절가 (없으면 null)
    private BigDecimal currentPrice;     // 이 메시지를 계산한 시세 (포지션이 닫혔으면 null)
}
