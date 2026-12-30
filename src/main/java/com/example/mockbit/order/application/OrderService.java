package com.example.mockbit.order.application;

import com.example.mockbit.account.application.AccountService;
import com.example.mockbit.account.application.TradingLock;
import com.example.mockbit.account.domain.Btc;
import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.common.infrastructure.redis.BtcPriceStore;
import com.example.mockbit.common.support.AfterCommit;
import com.example.mockbit.order.application.request.BuyLimitOrderAppRequest;
import com.example.mockbit.order.application.request.CancelLimitOrderAppRequest;
import com.example.mockbit.order.application.request.SellLimitOrderAppRequest;
import com.example.mockbit.order.application.response.BuyLimitOrderAppResponse;
import com.example.mockbit.order.application.response.CancelLimitOrderAppResponse;
import com.example.mockbit.order.application.response.PendingLimitOrdersAppResponse;
import com.example.mockbit.order.application.response.SellLimitOrderAppResponse;
import com.example.mockbit.order.domain.Order;
import com.example.mockbit.order.domain.repository.LimitOrderRepository;
import com.example.mockbit.order.infrastructure.LimitOrderEventPublisher;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

@Service
@RequiredArgsConstructor
@Slf4j
public class OrderService {

    private final LimitOrderRepository limitOrderRepository;
    private final LimitOrderEventPublisher limitOrderEventPublisher;
    private final PendingLimitOrderBook orderBook;
    private final PendingSellOrders pendingSellOrders;
    private final AccountService accountService;
    private final TradingLock tradingLock;
    private final BtcPriceStore btcPriceStore;

    /**
     * 지정가 매수: 증거금을 먼저 차감해 두고, 시세가 주문 가격에 닿으면 체결한다.
     * 증거금 차감과 주문 저장은 한 트랜잭션이라 둘 중 하나만 남는 일이 없다.
     */
    @Transactional
    public BuyLimitOrderAppResponse executeBuyLimitOrder(Long userId, BuyLimitOrderAppRequest request) {
        BigDecimal margin = OrderValidator.positiveAmount(request.orderPrice());
        OrderValidator.positiveAmount(request.price());
        int leverage = OrderValidator.leverage(request.leverage());
        String position = OrderValidator.position(request.position());
        String sellOrBuy = OrderValidator.side(request.sellOrBuy(), Order.BUY);

        tradingLock.acquire(userId);
        BigDecimal currentBtcPrice = btcPriceStore.getCurrentPrice();
        accountService.validatePositionOpenable(userId, position);
        accountService.reserveMargin(userId, margin);

        Order order = Order.builder()
                .price(request.price())
                .userId(userId)
                .orderedAt(String.valueOf(Instant.now()))
                .btcPrice(currentBtcPrice.toPlainString())
                .orderPrice(request.orderPrice())
                .leverage(leverage)
                .position(position)
                .sellOrBuy(sellOrBuy)
                .build();
        register(order);

        log.info("지정가 구매 주문이 등록되었습니다. - Order: {}", order);
        return BuyLimitOrderAppResponse.of(order);
    }

    /**
     * 지정가 매도: 원화는 건드리지 않고 주문만 등록한다.
     * 주문한 수량은 체결되거나 취소될 때까지 다른 매도에 쓸 수 없다.
     */
    @Transactional
    public SellLimitOrderAppResponse executeSellLimitOrder(Long userId, SellLimitOrderAppRequest request) {
        BigDecimal btcAmount = OrderValidator.positiveAmount(request.btcAmount());
        BigDecimal limitPrice = OrderValidator.positiveAmount(request.price());
        String sellOrBuy = OrderValidator.side(request.sellOrBuy(), Order.SELL);

        Btc btc = tradingLock.acquire(userId).btc();
        pendingSellOrders.validateSellable(userId, btc, btcAmount);
        BigDecimal currentBtcPrice = btcPriceStore.getCurrentPrice();

        Order order = Order.builder()
                .price(request.price())
                .userId(userId)
                .orderedAt(String.valueOf(Instant.now()))
                .btcPrice(currentBtcPrice.toPlainString())
                .orderPrice(btcAmount.multiply(limitPrice).setScale(0, RoundingMode.HALF_UP).toPlainString())
                .leverage(1)
                .position(btc.getPosition())
                .sellOrBuy(sellOrBuy)
                .btcAmount(btcAmount.toPlainString())
                .build();
        register(order);

        log.info("지정가 판매 주문이 등록되었습니다. - Order: {}", order);
        return SellLimitOrderAppResponse.of(order);
    }

    public Optional<Order> findOrderByOrderId(String orderId) {
        return limitOrderRepository.findById(orderId);
    }

    public PendingLimitOrdersAppResponse findOrderByUserId(Long userId) {
        List<Order> orders = limitOrderRepository.findByUserId(userId);
        if (orders.isEmpty()) {
            return null;
        }
        return PendingLimitOrdersAppResponse.of(orders);
    }

    @Transactional
    public CancelLimitOrderAppResponse deleteOrderByOrderId(Long userId, CancelLimitOrderAppRequest request) {
        String orderId = request.orderId();
        Order order = findOrderByOrderId(orderId)
                .orElseThrow(() -> new MockBitException(MockbitErrorCode.NO_ORDER_RESOURCE));

        if (!Objects.equals(order.getUserId(), userId)) {
            throw new MockBitException(MockbitErrorCode.USER_ID_NOT_EQUALS_ORDER);
        }

        tradingLock.acquire(userId);
        // 그 사이 체결된 주문이면 지울 것이 없다.
        if (!limitOrderRepository.delete(order)) {
            throw new MockBitException(MockbitErrorCode.NO_ORDER_RESOURCE);
        }
        if (order.isBuy()) {
            accountService.releaseMargin(userId, order.getMargin());
        }
        AfterCommit.run(() -> {
            orderBook.remove(order.getId());
            limitOrderEventPublisher.publishCancelled(order);
        });

        log.info("지정가 주문이 취소되었습니다. - Order: {}", order);
        return CancelLimitOrderAppResponse.of(orderId);
    }

    /**
     * 주문을 저장하고, 저장이 확정된 뒤에 체결 대기 색인에 올린다.
     */
    private void register(Order order) {
        limitOrderRepository.save(order);
        AfterCommit.run(() -> {
            orderBook.add(order);
            limitOrderEventPublisher.publishCreated(order);
        });
    }
}
