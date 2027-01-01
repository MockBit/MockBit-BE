package com.example.mockbit.account.application;

import com.example.mockbit.account.application.response.PositionAppResponse;
import com.example.mockbit.account.domain.Position;
import com.example.mockbit.account.domain.repository.PositionRepository;
import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.common.infrastructure.redis.PriceStore;
import com.example.mockbit.market.domain.Market;
import com.example.mockbit.order.application.PendingSellOrders;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * 포지션 조회와 익절·손절 설정.
 */
@Service
@RequiredArgsConstructor
public class PositionService {

    private final PositionRepository positionRepository;
    private final TradingLock tradingLock;
    private final PendingSellOrders pendingSellOrders;
    private final PriceStore priceStore;

    @Transactional(readOnly = true)
    public PositionAppResponse getPosition(Long userId, Market market) {
        // 아직 거래한 적 없는 종목이면 빈 포지션으로 답한다.
        Position position = positionRepository.findByUserIdAndMarket(userId, market)
                .orElseGet(() -> Position.unopened(market));
        return PositionAppResponse.of(position, pendingSellOrders.sellableAmount(userId, position));
    }


    /**
     * 익절가·손절가를 통째로 바꾼다. 비어 있으면 해제한다.
     * 시세가 설정한 가격에 닿으면 포지션 전량을 그 시세에 닫는다.
     */
    @Transactional
    public PositionAppResponse changeTakeProfitAndStopLoss(Long userId, Market market, String takeProfitPrice, String stopLossPrice) {
        BigDecimal takeProfit = parsePrice(takeProfitPrice);
        BigDecimal stopLoss = parsePrice(stopLossPrice);

        Position position = tradingLock.acquire(userId, market).position();
        position.changeTakeProfitAndStopLoss(takeProfit, stopLoss, priceStore.getCurrentPrice(market));
        return PositionAppResponse.of(position, pendingSellOrders.sellableAmount(userId, position));
    }


    private BigDecimal parsePrice(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return new BigDecimal(value.trim());
        } catch (NumberFormatException e) {
            throw new MockBitException(MockbitErrorCode.INVALID_TP_SL, "가격은 숫자여야 합니다.");
        }
    }
}
