package com.example.mockbit.account.application;

import com.example.mockbit.account.domain.Btc;
import com.example.mockbit.account.domain.repository.BtcRepository;
import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.common.infrastructure.websocket.ProfitUpdate;
import com.example.mockbit.common.infrastructure.websocket.RealTimeProfitWebSocketHandler;
import com.example.mockbit.common.support.AfterCommit;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class BtcService {

    private final BtcRepository btcRepository;
    private final RealTimeProfitWebSocketHandler webSocketHandler;
    private final PositionTriggerService positionTriggerService;

    /**
     * 시세 한 건에 대해 한 사용자의 포지션을 처리한다.
     * 강제 청산·손절·익절 조건에 닿았으면 포지션을 닫고, 아니면 수익률을 화면에 보낸다.
     *
     * 여기서는 잠금 없이 읽기만 하고 트랜잭션도 열지 않는다. 포지션을 닫는 일은 PositionTriggerService가
     * 잠금으로 시작하는 별도 트랜잭션에서 하므로, 잠금을 잡기 전에 읽은 값으로 닫는 일이 없다.
     */
    public void updateProfitAndCheckLiquidation(Long userId, BigDecimal currentBtcPrice) {
        Btc btc = getBtcByUserId(userId);
        if (!btc.hasPosition()) {
            return;
        }

        if (PositionTriggerService.triggerOf(btc, currentBtcPrice) != null) {
            if (positionTriggerService.closeIfTriggered(userId, currentBtcPrice)) {
                send(userId, closedUpdateOf(userId));
            }
            return;
        }

        send(userId, profitUpdateOf(userId, btc, currentBtcPrice));
    }

    /**
     * 매도 체결로 포지션이 모두 닫혔으면 화면이 포지션과 평단가 표시를 지울 수 있게 알린다.
     * 포지션이 남아 있으면 다음 시세 때 보내는 수익률 메시지에 바뀐 값이 실린다.
     */
    public void notifyIfPositionClosed(Long userId) {
        if (!getBtcByUserId(userId).hasPosition()) {
            ProfitUpdate closedUpdate = closedUpdateOf(userId);
            AfterCommit.run(() -> send(userId, closedUpdate));
        }
    }

    public String getAvgEntryPriceByUserId(Long userId) {
        return toPlainString(getBtcByUserId(userId).getAvgEntryPrice());
    }

    public String getBtcBalanceByUserId(Long userId) {
        return toPlainString(getBtcByUserId(userId).getBtcBalance());
    }

    public String getLiquidationPriceByUserId(Long userId) {
        return toPlainString(getBtcByUserId(userId).getLiquidationPrice());
    }

    public Btc getBtcByUserId(Long userId) {
        return btcRepository.findByUserId(userId)
                .orElseThrow(() -> new MockBitException(MockbitErrorCode.BTC_NOT_FOUND));
    }

    public List<Long> getAllUserIdsWithBtc() {
        return btcRepository.findAllUserIdsWithBtcBalance();
    }

    private ProfitUpdate profitUpdateOf(Long userId, Btc btc, BigDecimal currentBtcPrice) {
        BigDecimal investedAmount = btc.getBtcBalance().multiply(btc.getAvgEntryPrice());
        BigDecimal profitAmount = btc.calculateProfit(currentBtcPrice);
        BigDecimal profitRate = investedAmount.signum() > 0
                ? profitAmount.divide(investedAmount, 8, RoundingMode.HALF_UP).multiply(BigDecimal.valueOf(100))
                : BigDecimal.ZERO;

        ProfitUpdate profitUpdate = new ProfitUpdate();
        profitUpdate.setUserId(userId);
        profitUpdate.setProfitAmount(profitAmount);
        profitUpdate.setProfitRate(profitRate);
        profitUpdate.setRoe(btc.returnOnMargin(currentBtcPrice));
        profitUpdate.setPosition(btc.getPosition());
        profitUpdate.setBtcBalance(btc.getBtcBalance());
        profitUpdate.setAvgEntryPrice(btc.getAvgEntryPrice());
        profitUpdate.setLiquidationPrice(btc.getLiquidationPrice());
        profitUpdate.setMarginRatio(btc.marginRatio(currentBtcPrice));
        profitUpdate.setTakeProfitPrice(btc.getTakeProfitPrice());
        profitUpdate.setStopLossPrice(btc.getStopLossPrice());
        profitUpdate.setCurrentPrice(currentBtcPrice);
        return profitUpdate;
    }

    /** 포지션이 닫혔다는 메시지. 화면은 이 메시지를 받으면 포지션·평단가·청산가 표시를 지운다. */
    private ProfitUpdate closedUpdateOf(Long userId) {
        BigDecimal zero = BigDecimal.ZERO.setScale(8, RoundingMode.HALF_UP);
        ProfitUpdate profitUpdate = new ProfitUpdate();
        profitUpdate.setUserId(userId);
        profitUpdate.setProfitAmount(BigDecimal.ZERO);
        profitUpdate.setProfitRate(BigDecimal.ZERO);
        profitUpdate.setRoe(BigDecimal.ZERO);
        profitUpdate.setPosition(Btc.NONE);
        profitUpdate.setBtcBalance(zero);
        profitUpdate.setAvgEntryPrice(zero);
        profitUpdate.setMarginRatio(BigDecimal.ZERO);
        return profitUpdate;
    }

    /**
     * 전송 실패가 청산이나 체결을 막지 않도록 예외는 기록만 한다.
     */
    private void send(Long userId, ProfitUpdate profitUpdate) {
        try {
            webSocketHandler.sendProfitUpdate(userId.toString(), profitUpdate);
        } catch (Exception e) {
            log.error("WebSocket 전송 실패 - User: {}, Error: {}", userId, e.getMessage());
        }
    }

    /** 값이 없으면 기존 응답 형식대로 문자열 "null"을 돌려준다. */
    private String toPlainString(BigDecimal value) {
        return value == null ? "null" : value.toPlainString();
    }
}
