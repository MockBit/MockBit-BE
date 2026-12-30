package com.example.mockbit.account.application;

import com.example.mockbit.account.application.response.PositionAppResponse;
import com.example.mockbit.account.domain.Btc;
import com.example.mockbit.account.domain.repository.BtcRepository;
import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.common.infrastructure.redis.BtcPriceStore;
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

    private final BtcRepository btcRepository;
    private final TradingLock tradingLock;
    private final PendingSellOrders pendingSellOrders;
    private final BtcPriceStore btcPriceStore;

    @Transactional(readOnly = true)
    public PositionAppResponse getPosition(Long userId) {
        Btc btc = getBtc(userId);
        return PositionAppResponse.of(btc, pendingSellOrders.sellableAmount(userId, btc));
    }

    /** 판매 가능 수량 = 보유 수량 - 미체결 지정가 매도 수량 */
    @Transactional(readOnly = true)
    public String getSellableBtc(Long userId) {
        return pendingSellOrders.sellableAmount(userId, getBtc(userId))
                .setScale(8, RoundingMode.HALF_UP)
                .toPlainString();
    }

    /**
     * 익절가·손절가를 통째로 바꾼다. 비어 있으면 해제한다.
     * 시세가 설정한 가격에 닿으면 포지션 전량을 그 시세에 닫는다.
     */
    @Transactional
    public PositionAppResponse changeTakeProfitAndStopLoss(Long userId, String takeProfitPrice, String stopLossPrice) {
        BigDecimal takeProfit = parsePrice(takeProfitPrice);
        BigDecimal stopLoss = parsePrice(stopLossPrice);

        Btc btc = tradingLock.acquire(userId).btc();
        btc.changeTakeProfitAndStopLoss(takeProfit, stopLoss, btcPriceStore.getCurrentPrice());
        return PositionAppResponse.of(btc, pendingSellOrders.sellableAmount(userId, btc));
    }

    private Btc getBtc(Long userId) {
        return btcRepository.findByUserId(userId)
                .orElseThrow(() -> new MockBitException(MockbitErrorCode.BTC_NOT_FOUND));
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
