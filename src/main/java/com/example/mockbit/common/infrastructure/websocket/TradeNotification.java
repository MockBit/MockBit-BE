package com.example.mockbit.common.infrastructure.websocket;

/**
 * 체결·청산 알림 메시지.
 *
 * @param type  항상 NOTIFICATION. 수익률 메시지(PROFIT)와 구분한다.
 * @param event LIMIT_FILLED, LIMIT_REJECTED, TAKE_PROFIT, STOP_LOSS, LIQUIDATION
 * @param trade 매매기록 한 건과 같은 형식. 체결 없이 취소만 된 경우 null
 */
public record TradeNotification(String type, String event, String message, Object trade) {

    public static final String TYPE = "NOTIFICATION";

    public static TradeNotification of(String event, String message, Object trade) {
        return new TradeNotification(TYPE, event, message, trade);
    }
}
