package com.example.mockbit.account.application;

import com.example.mockbit.account.domain.Position;
import com.example.mockbit.account.domain.repository.PositionRepository;
import com.example.mockbit.common.infrastructure.websocket.ProfitUpdate;
import com.example.mockbit.common.infrastructure.websocket.RealTimeProfitWebSocketHandler;
import com.example.mockbit.common.support.AfterCommit;
import com.example.mockbit.market.domain.Market;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/**
 * 시세가 들어올 때마다 열린 포지션의 손익을 화면에 보내고, 청산·손절·익절 조건에 닿은 포지션을 닫게 한다.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class PositionTickService {

    private final PositionRepository positionRepository;
    private final RealTimeProfitWebSocketHandler webSocketHandler;
    private final PositionTriggerService positionTriggerService;

    /**
     * 한 종목의 시세 한 건에 대해 한 사용자의 포지션을 처리한다.
     * 강제 청산·손절·익절 조건에 닿았으면 포지션을 닫고, 아니면 수익률을 화면에 보낸다.
     *
     * 여기서는 잠금 없이 읽기만 하고 트랜잭션도 열지 않는다. 포지션을 닫는 일은 PositionTriggerService가
     * 잠금으로 시작하는 별도 트랜잭션에서 하므로, 잠금을 잡기 전에 읽은 값으로 닫는 일이 없다.
     */
    public void handleTick(Long userId, Market market, BigDecimal currentPrice) {
        Position position = positionRepository.findByUserIdAndMarket(userId, market).orElse(null);
        if (position == null || !position.hasPosition()) {
            return;
        }

        if (PositionTriggerService.triggerOf(position, currentPrice) != null) {
            if (positionTriggerService.closeIfTriggered(userId, market, currentPrice)) {
                send(userId, closedUpdateOf(userId, market));
            }
            return;
        }

        send(userId, profitUpdateOf(userId, position, currentPrice));
    }

    /**
     * 매도 체결로 포지션이 모두 닫혔으면 화면이 포지션과 평단가 표시를 지울 수 있게 알린다.
     * 포지션이 남아 있으면 다음 시세 때 보내는 수익률 메시지에 바뀐 값이 실린다.
     */
    public void notifyIfPositionClosed(Long userId, Market market) {
        boolean open = positionRepository.findByUserIdAndMarket(userId, market)
                .map(Position::hasPosition)
                .orElse(false);
        if (!open) {
            ProfitUpdate closedUpdate = closedUpdateOf(userId, market);
            AfterCommit.run(() -> send(userId, closedUpdate));
        }
    }

    public List<Long> findUserIdsWithOpenPosition(Market market) {
        return positionRepository.findUserIdsWithOpenPosition(market);
    }

    private ProfitUpdate profitUpdateOf(Long userId, Position position, BigDecimal currentPrice) {
        BigDecimal investedAmount = position.getQuantity().multiply(position.getAvgEntryPrice());
        BigDecimal profitAmount = position.calculateProfit(currentPrice);
        BigDecimal profitRate = investedAmount.signum() > 0
                ? profitAmount.divide(investedAmount, 8, RoundingMode.HALF_UP).multiply(BigDecimal.valueOf(100))
                : BigDecimal.ZERO;

        ProfitUpdate profitUpdate = new ProfitUpdate();
        profitUpdate.setUserId(userId);
        profitUpdate.setSymbol(position.getMarket().symbol());
        profitUpdate.setProfitAmount(profitAmount);
        profitUpdate.setProfitRate(profitRate);
        profitUpdate.setRoe(position.returnOnMargin(currentPrice));
        profitUpdate.setPosition(position.getSide());
        profitUpdate.setQuantity(position.getQuantity());
        profitUpdate.setAvgEntryPrice(position.getAvgEntryPrice());
        profitUpdate.setLiquidationPrice(position.getLiquidationPrice());
        profitUpdate.setMarginRatio(position.marginRatio(currentPrice));
        profitUpdate.setTakeProfitPrice(position.getTakeProfitPrice());
        profitUpdate.setStopLossPrice(position.getStopLossPrice());
        profitUpdate.setCurrentPrice(currentPrice);
        return profitUpdate;
    }

    /** 포지션이 닫혔다는 메시지. 화면은 이 메시지를 받으면 그 종목의 포지션·평단가·청산가 표시를 지운다. */
    private ProfitUpdate closedUpdateOf(Long userId, Market market) {
        BigDecimal zero = BigDecimal.ZERO.setScale(8, RoundingMode.HALF_UP);

        ProfitUpdate profitUpdate = new ProfitUpdate();
        profitUpdate.setUserId(userId);
        profitUpdate.setSymbol(market.symbol());
        profitUpdate.setProfitAmount(BigDecimal.ZERO);
        profitUpdate.setProfitRate(BigDecimal.ZERO);
        profitUpdate.setRoe(BigDecimal.ZERO);
        profitUpdate.setPosition(Position.NONE);
        profitUpdate.setQuantity(zero);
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
}
