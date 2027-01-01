package com.example.mockbit.account.application;

import com.example.mockbit.account.domain.ClosedPosition;
import com.example.mockbit.account.domain.Position;
import com.example.mockbit.account.domain.RealizedProfit;
import com.example.mockbit.account.domain.repository.RealizedProfitRepository;
import com.example.mockbit.market.domain.Market;
import com.example.mockbit.order.application.PendingSellOrders;
import com.example.mockbit.order.application.TradeNotifier;
import com.example.mockbit.order.domain.OrderResult;
import com.example.mockbit.order.domain.repository.OrderResultRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;

/**
 * 시세가 강제 청산가·손절가·익절가에 닿았을 때 포지션 전량을 닫는다.
 * 한 번의 닫기가 한 트랜잭션이고, 그 첫 작업이 사용자 잠금이다.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class PositionTriggerService {

    private final TradingLock tradingLock;
    private final OrderResultRepository orderResultRepository;
    private final RealizedProfitRepository realizedProfitRepository;
    private final PendingSellOrders pendingSellOrders;
    private final TradeNotifier tradeNotifier;

    /**
     * 강제 청산이 가장 먼저고, 그다음 손절, 익절 순이다. 해당 없으면 null.
     */
    public static String triggerOf(Position position, BigDecimal currentPrice) {
        if (position.isLiquidationTriggered(currentPrice)) {
            return OrderResult.LIQUIDATION;
        }
        if (position.isStopLossTriggered(currentPrice)) {
            return OrderResult.STOP_LOSS;
        }
        if (position.isTakeProfitTriggered(currentPrice)) {
            return OrderResult.TAKE_PROFIT;
        }
        return null;
    }

    /**
     * 잠금을 잡은 뒤 조건을 다시 확인한다. 그 사이 사용자가 직접 팔았거나 익절·손절가를 바꿨으면 아무것도 하지 않는다.
     *
     * @return 포지션을 닫았으면 true
     */
    @Transactional
    public boolean closeIfTriggered(Long userId, Market market, BigDecimal currentPrice) {
        TradingLock.LockedAccount locked = tradingLock.acquire(userId, market);
        Position position = locked.position();
        String trigger = triggerOf(position, currentPrice);
        if (trigger == null) {
            return false;
        }

        boolean liquidation = OrderResult.LIQUIDATION.equals(trigger);
        BigDecimal notional = position.getQuantity().multiply(currentPrice).setScale(0, RoundingMode.HALF_UP);
        ClosedPosition closed = liquidation
                ? position.executeLiquidation(currentPrice)
                : position.reduce(position.getQuantity(), currentPrice);
        locked.account().refundBalance(closed.settlement());

        Instant now = Instant.now();
        OrderResult result = new OrderResult(
                userId,
                market,
                currentPrice.toPlainString(),
                now.toString(),
                currentPrice.toPlainString(),
                notional.toPlainString(),
                0,
                closed.side(),
                "SELL"
        );
        result.recordClose(trigger, closed);
        orderResultRepository.save(result);
        realizedProfitRepository.save(liquidation
                ? RealizedProfit.ofLiquidation(userId, closed, now)
                : RealizedProfit.ofSell(userId, closed, now));

        // 포지션이 없어졌으니 이 종목에 남은 지정가 매도 주문은 체결될 수 없다.
        pendingSellOrders.cancelAll(userId, market);

        tradeNotifier.notifyAfterCommit(userId, trigger, messageOf(trigger), result);
        log.info("포지션이 닫혔습니다. - User: {}, Market: {}, Trigger: {}, Price: {}", userId, market, trigger, currentPrice.toPlainString());
        return true;
    }

    private String messageOf(String trigger) {
        return switch (trigger) {
            case OrderResult.LIQUIDATION -> "포지션이 강제 청산되었습니다.";
            case OrderResult.STOP_LOSS -> "손절가에 도달해 포지션을 종료했습니다.";
            default -> "익절가에 도달해 포지션을 종료했습니다.";
        };
    }
}
