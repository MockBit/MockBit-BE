package com.example.mockbit.order.application;

import com.example.mockbit.account.application.AccountService;
import com.example.mockbit.account.application.PositionTickService;
import com.example.mockbit.account.application.TradingLock;
import com.example.mockbit.account.domain.ClosedPosition;
import com.example.mockbit.account.domain.Position;
import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.common.infrastructure.redis.PriceStore;
import com.example.mockbit.market.domain.Market;
import com.example.mockbit.order.application.request.BuyMarketOrderAppRequest;
import com.example.mockbit.order.application.request.SellMarketOrderAppRequest;
import com.example.mockbit.order.application.response.BuyMarketOrderAppResponse;
import com.example.mockbit.order.application.response.SellMarketOrderAppResponse;
import com.example.mockbit.order.domain.Order;
import com.example.mockbit.order.domain.OrderResult;
import com.example.mockbit.order.domain.repository.LimitOrderRepository;
import com.example.mockbit.order.domain.repository.OrderResultRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;

@Service
@Slf4j
@RequiredArgsConstructor
public class OrderResultService {

    private final OrderResultRepository orderResultRepository;
    private final LimitOrderRepository limitOrderRepository;
    private final PendingSellOrders pendingSellOrders;
    private final AccountService accountService;
    private final PositionTickService positionTickService;
    private final TradingLock tradingLock;
    private final TradeNotifier tradeNotifier;
    private final PriceStore priceStore;

    /**
     * 지정가 주문 한 건을 주문 가격에 체결한다.
     * 잔고·포지션 변경, 미체결 주문 삭제, 체결 기록이 한 트랜잭션이라 실패하면 주문은 그대로 남는다.
     *
     * @return 체결했으면 true, 이미 취소·체결된 주문이라 할 일이 없으면 false
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean fillLimitOrder(Order order) {
        Long userId = order.getUserId();
        Market market = order.getMarket();
        tradingLock.lockAccount(userId);

        // 취소도 같은 잠금을 잡으므로, 지금 남아 있는 주문은 이 트랜잭션이 끝날 때까지 남아 있다.
        if (limitOrderRepository.findById(order.getId()).isEmpty()) {
            return false;
        }

        OrderResult orderResult = OrderResult.fromOrder(order);
        String message;
        if (order.isBuy()) {
            BigDecimal filledQuantity = accountService.openReservedPosition(
                    userId, market, order.getMargin(), order.getLimitPrice(), order.getLeverage(), order.getPosition());
            orderResult.recordOpen(OrderResult.LIMIT, filledQuantity, order.getMargin());
            message = "지정가 진입 주문이 체결되었습니다.";
        } else if (order.isSell()) {
            ClosedPosition closed = accountService.closePosition(
                    userId, market, order.getSellAmount(), order.getLimitPrice(), order.getPosition());
            orderResult.recordClose(OrderResult.LIMIT, closed);
            positionTickService.notifyIfPositionClosed(userId, market);
            message = "지정가 종료 주문이 체결되었습니다.";
        } else {
            throw new MockBitException(MockbitErrorCode.INVALID_ORDER_TYPE);
        }

        if (!limitOrderRepository.delete(order)) {
            throw new IllegalStateException("체결한 지정가 주문을 미체결 목록에서 지우지 못했습니다. - Order: " + order.getId());
        }
        orderResultRepository.save(orderResult);
        tradeNotifier.notifyAfterCommit(userId, TradeNotifier.LIMIT_FILLED, message, orderResult);

        log.info("지정가 주문이 채결되었습니다. - User: {}, Market: {}, Price: {}", userId, market, order.getPrice());
        return true;
    }

    /**
     * 체결할 수 없게 된 지정가 주문을 지우고, 매수 주문이면 미리 차감한 증거금을 돌려준다.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void rejectLimitOrder(Order order, String reason) {
        Long userId = order.getUserId();
        tradingLock.lockAccount(userId);
        if (!limitOrderRepository.delete(order)) {
            return;
        }
        if (order.isBuy()) {
            accountService.releaseMargin(userId, order.getMargin());
        }
        tradeNotifier.notifyAfterCommit(userId, TradeNotifier.LIMIT_REJECTED,
                "지정가 주문을 체결할 수 없어 취소했습니다. (" + reason + ")", null);
    }

    @Transactional
    public BuyMarketOrderAppResponse executeBuyMarketOrder(Long userId, BuyMarketOrderAppRequest request) {
        Market market = Market.from(request.symbol());
        BigDecimal margin = OrderValidator.positiveAmount(request.orderPrice());
        int leverage = OrderValidator.leverage(request.leverage());
        String position = OrderValidator.position(request.position());
        String sellOrBuy = OrderValidator.side(request.sellOrBuy(), Order.BUY);

        tradingLock.lockAccount(userId);
        BigDecimal currentPrice = priceStore.getCurrentPrice(market);

        OrderResult orderResult = new OrderResult(
                userId,
                market,
                currentPrice.toPlainString(),
                String.valueOf(Instant.now()),
                currentPrice.toPlainString(),
                request.orderPrice(),
                leverage,
                position,
                sellOrBuy
        );

        try {
            BigDecimal filledQuantity = accountService.buyAtMarket(userId, market, margin, currentPrice, leverage, position);
            orderResult.recordOpen(OrderResult.MARKET, filledQuantity, margin);
            orderResultRepository.save(orderResult);
            log.info("시장가 구매 주문이 채결되었습니다. - User: {}, Market: {}, Price: {}", userId, market, currentPrice.toPlainString());
        } catch (MockBitException e) {
            throw e;
        } catch (Exception e) {
            throw new MockBitException(MockbitErrorCode.MARKET_ORDER_ERROR, e);
        }

        return BuyMarketOrderAppResponse.of(orderResult);
    }

    /**
     * 시장가 매도. 미체결 지정가 매도 주문에 묶인 수량은 팔 수 없다.
     */
    @Transactional
    public SellMarketOrderAppResponse executeSellMarketOrder(Long userId, SellMarketOrderAppRequest request) {
        Market market = Market.from(request.symbol());
        BigDecimal quantity = OrderValidator.positiveAmount(request.quantity());
        String sellOrBuy = OrderValidator.side(request.sellOrBuy(), Order.SELL);

        Position position = tradingLock.acquire(userId, market).position();
        pendingSellOrders.validateSellable(userId, position, quantity);
        BigDecimal currentPrice = priceStore.getCurrentPrice(market);

        OrderResult orderResult = new OrderResult(
                userId,
                market,
                currentPrice.toPlainString(),
                String.valueOf(Instant.now()),
                currentPrice.toPlainString(),
                quantity.multiply(currentPrice).setScale(0, RoundingMode.HALF_UP).toPlainString(),
                0,
                position.getSide(),
                sellOrBuy
        );

        try {
            ClosedPosition closed = accountService.closePosition(userId, market, quantity, currentPrice, null);
            orderResult.recordClose(OrderResult.MARKET, closed);
            orderResultRepository.save(orderResult);
            positionTickService.notifyIfPositionClosed(userId, market);
            log.info("시장가 판매 주문이 채결되었습니다. - User: {}, Market: {}, Price: {}", userId, market, currentPrice.toPlainString());
        } catch (MockBitException e) {
            throw e;
        } catch (Exception e) {
            throw new MockBitException(MockbitErrorCode.MARKET_ORDER_ERROR, e);
        }

        return SellMarketOrderAppResponse.of(orderResult);
    }
}
