package com.example.mockbit.common.infrastructure.kafka;

import com.example.mockbit.account.application.BtcService;
import com.example.mockbit.common.infrastructure.redis.BtcPriceStore;
import com.example.mockbit.order.application.LimitOrderMatchingService;
import com.example.mockbit.order.domain.Order;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;

@Service
@Slf4j
@RequiredArgsConstructor
public class KafkaConsumerService {

    private final BtcPriceStore btcPriceStore;
    private final BtcService btcService;
    private final LimitOrderMatchingService limitOrderMatchingService;
    private final ObjectMapper objectMapper;

    /**
     * 시세 한 건을 받아 현재가 저장 → 수익률 전송·청산 → 지정가 체결 순으로 처리한다.
     * 한 사용자나 한 주문의 실패가 나머지 처리를 막지 않는다.
     */
    @KafkaListener(topics = "${spring.kafka.topic.btc-price}", groupId = "${spring.kafka.consumer.group-id}")
    public void consumeBtcPrice(String currentBtcPrice) {
        BigDecimal btcPrice;
        try {
            btcPrice = new BigDecimal(currentBtcPrice.trim());
        } catch (NumberFormatException e) {
            log.error("시세 메시지를 숫자로 읽을 수 없습니다. - Message: {}", currentBtcPrice);
            return;
        }

        try {
            btcPriceStore.save(btcPrice);
            updatePositions(btcPrice);
            limitOrderMatchingService.matchAndFill(btcPrice);
        } catch (Exception e) {
            log.error("시세 처리 중 오류가 발생했습니다. - Price: {}, Error: {}", btcPrice.toPlainString(), e.getMessage(), e);
        }
    }

    @KafkaListener(topics = "${spring.kafka.topic.create-limit-order}", groupId = "${spring.kafka.consumer.group-id}")
    public void consumeLimitOrders(String message) {
        try {
            limitOrderMatchingService.register(objectMapper.readValue(message, Order.class));
        } catch (Exception e) {
            log.error("지정가 주문 메시지를 처리하지 못했습니다. - Message: {}, Error: {}", message, e.getMessage());
        }
    }

    @KafkaListener(topics = "${spring.kafka.topic.cancel-limit-order}", groupId = "${spring.kafka.consumer.group-id}")
    public void consumeCancelOrder(String message) {
        try {
            limitOrderMatchingService.unregister(objectMapper.readValue(message, Order.class).getId());
        } catch (Exception e) {
            log.error("지정가 주문 취소 메시지를 처리하지 못했습니다. - Message: {}, Error: {}", message, e.getMessage());
        }
    }

    private void updatePositions(BigDecimal btcPrice) {
        for (Long userId : btcService.getAllUserIdsWithBtc()) {
            try {
                btcService.updateProfitAndCheckLiquidation(userId, btcPrice);
            } catch (Exception e) {
                log.error("포지션 갱신에 실패했습니다. - User: {}, Error: {}", userId, e.getMessage());
            }
        }
    }
}
