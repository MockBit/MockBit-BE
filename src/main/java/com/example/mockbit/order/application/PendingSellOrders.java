package com.example.mockbit.order.application;

import com.example.mockbit.account.domain.Position;
import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.common.support.AfterCommit;
import com.example.mockbit.market.domain.Market;
import com.example.mockbit.order.domain.Order;
import com.example.mockbit.order.domain.repository.LimitOrderRepository;
import com.example.mockbit.order.infrastructure.LimitOrderEventPublisher;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.List;

/**
 * 미체결 지정가 매도 주문이 묶어 둔 수량을 다룬다.
 * 판매 가능 수량 = 보유 수량 - 같은 종목의 미체결 지정가 매도 수량.
 */
@Component
@RequiredArgsConstructor
public class PendingSellOrders {

    private final LimitOrderRepository limitOrderRepository;
    private final PendingLimitOrderBook orderBook;
    private final LimitOrderEventPublisher eventPublisher;

    public BigDecimal reservedAmount(Long userId, Market market) {
        return limitOrderRepository.findByUserId(userId).stream()
                .filter(order -> order.isSell() && order.getMarket() == market)
                .map(Order::getSellAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public BigDecimal sellableAmount(Long userId, Position position) {
        return position.getQuantity().subtract(reservedAmount(userId, position.getMarket())).max(BigDecimal.ZERO);
    }

    /**
     * 새 매도(시장가·지정가)가 판매 가능 수량 안인지 확인한다. 사용자 잠금을 잡은 뒤에 부른다.
     */
    public void validateSellable(Long userId, Position position, BigDecimal quantity) {
        if (!position.hasEnough(quantity)) {
            throw new MockBitException(MockbitErrorCode.NOT_ENOUGH_QUANTITY);
        }
        if (quantity.compareTo(sellableAmount(userId, position)) > 0) {
            throw new MockBitException(MockbitErrorCode.QUANTITY_LOCKED_IN_ORDERS);
        }
    }

    /**
     * 포지션이 모두 닫혔을 때(강제 청산, 익절, 손절) 더는 체결될 수 없는 매도 주문을 지운다.
     */
    public List<Order> cancelAll(Long userId, Market market) {
        List<Order> cancelled = limitOrderRepository.findByUserId(userId).stream()
                .filter(order -> order.isSell() && order.getMarket() == market)
                .filter(limitOrderRepository::delete)
                .toList();
        cancelled.forEach(order -> AfterCommit.run(() -> {
            orderBook.remove(order.getId());
            eventPublisher.publishCancelled(order);
        }));
        return cancelled;
    }
}
