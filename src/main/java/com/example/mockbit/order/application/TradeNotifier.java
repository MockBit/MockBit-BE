package com.example.mockbit.order.application;

import com.example.mockbit.common.infrastructure.websocket.RealTimeProfitWebSocketHandler;
import com.example.mockbit.common.infrastructure.websocket.TradeNotification;
import com.example.mockbit.common.support.AfterCommit;
import com.example.mockbit.order.application.response.TradeAppResponse;
import com.example.mockbit.order.domain.OrderResult;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 사용자가 직접 누르지 않았는데 일어난 체결(지정가 체결, 익절, 손절, 강제 청산)을 화면에 알린다.
 * 변경이 확정된 뒤에 보내므로, 화면이 알림을 받고 곧바로 다시 조회해도 바뀐 값을 읽는다.
 */
@Component
@RequiredArgsConstructor
public class TradeNotifier {

    public static final String LIMIT_FILLED = "LIMIT_FILLED";
    public static final String LIMIT_REJECTED = "LIMIT_REJECTED";
    public static final String TAKE_PROFIT = "TAKE_PROFIT";
    public static final String STOP_LOSS = "STOP_LOSS";
    public static final String LIQUIDATION = "LIQUIDATION";

    private final RealTimeProfitWebSocketHandler webSocketHandler;

    /**
     * @param result 체결 기록. 체결 없이 취소만 된 경우 null
     */
    public void notifyAfterCommit(Long userId, String event, String message, OrderResult result) {
        AfterCommit.run(() -> webSocketHandler.sendNotification(
                userId,
                TradeNotification.of(event, message, result == null ? null : TradeAppResponse.of(result))
        ));
    }
}
