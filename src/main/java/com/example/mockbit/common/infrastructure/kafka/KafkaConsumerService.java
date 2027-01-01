package com.example.mockbit.common.infrastructure.kafka;

import com.example.mockbit.account.application.PositionTickService;
import com.example.mockbit.common.infrastructure.redis.PriceStore;
import com.example.mockbit.market.domain.Market;
import com.example.mockbit.order.application.LimitOrderMatchingService;
import com.example.mockbit.order.domain.Order;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;

@Service
@Slf4j
@RequiredArgsConstructor
public class KafkaConsumerService {

    /** 종목 구분이 생기기 전에 시세 메시지에 붙이던 키. 이 키나 키 없는 메시지는 기본 종목의 시세로 본다. */
    static final String LEGACY_PRICE_KEY = "current-price";

    private final PriceStore priceStore;
    private final PositionTickService positionTickService;
    private final LimitOrderMatchingService limitOrderMatchingService;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    /**
     * 시세 메시지: 키 = 종목 기호(BTC 등), 값 = 가격.
     */
    @KafkaListener(topics = "${spring.kafka.topic.btc-price}", groupId = "${spring.kafka.consumer.group-id}")
    public void consumePrice(ConsumerRecord<String, String> record) {
        handlePrice(record.key(), record.value(), receivedAtOf(record));
    }

    /**
     * 지금 막 받은 시세로 처리한다.
     */
    public void handlePrice(String key, String value) {
        handlePrice(key, value, clock.instant());
    }

    /**
     * 한 종목의 시세 한 건을 받아 현재가 저장 → 수익률 전송·청산 → 지정가 체결 순으로 처리한다.
     * 한 사용자나 한 주문의 실패가 나머지 처리를 막지 않는다.
     *
     * @param receivedAt 거래소에서 이 시세를 받은 시각. 현재가가 얼마나 새것인지 따질 때 쓴다.
     */
    public void handlePrice(String key, String value, Instant receivedAt) {
        Market market = marketOf(key);
        if (market == null) {
            log.warn("지원하지 않는 종목의 시세 메시지를 건너뜁니다. - Key: {}", key);
            return;
        }

        BigDecimal price;
        try {
            price = new BigDecimal(value.trim());
        } catch (NumberFormatException | NullPointerException e) {
            log.error("시세 메시지를 숫자로 읽을 수 없습니다. - Market: {}, Message: {}", market, value);
            return;
        }

        try {
            priceStore.save(market, price, receivedAt);
            updatePositions(market, price);
            limitOrderMatchingService.matchAndFill(market, price);
        } catch (Exception e) {
            log.error("시세 처리 중 오류가 발생했습니다. - Market: {}, Price: {}, Error: {}",
                    market, price.toPlainString(), e.getMessage(), e);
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

    /** 시세 메시지가 토픽에 올라온 시각. 시각이 없는 메시지는 지금 받은 것으로 본다. */
    private Instant receivedAtOf(ConsumerRecord<String, String> record) {
        return record.timestamp() > 0 ? Instant.ofEpochMilli(record.timestamp()) : clock.instant();
    }

    private Market marketOf(String key) {
        if (key == null || key.isBlank() || LEGACY_PRICE_KEY.equals(key)) {
            return Market.DEFAULT;
        }
        return Market.find(key).orElse(null);
    }

    private void updatePositions(Market market, BigDecimal price) {
        for (Long userId : positionTickService.findUserIdsWithOpenPosition(market)) {
            try {
                positionTickService.handleTick(userId, market, price);
            } catch (Exception e) {
                log.error("포지션 갱신에 실패했습니다. - User: {}, Market: {}, Error: {}", userId, market, e.getMessage());
            }
        }
    }
}
