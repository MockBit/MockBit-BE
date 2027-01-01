package com.example.mockbit.common;

import com.example.mockbit.account.application.PositionTickService;
import com.example.mockbit.common.infrastructure.kafka.KafkaConsumerService;
import com.example.mockbit.common.infrastructure.redis.PriceStore;
import com.example.mockbit.market.domain.Market;
import com.example.mockbit.order.application.LimitOrderMatchingService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class KafkaConsumerServiceTest {

    private static final BigDecimal PRICE = new BigDecimal("100000000");

    @Mock
    private PriceStore priceStore;

    @Mock
    private PositionTickService positionTickService;

    @Mock
    private LimitOrderMatchingService limitOrderMatchingService;

    private static final Instant NOW = Instant.parse("2027-01-01T09:00:00Z");

    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);

    private KafkaConsumerService consumer;

    @BeforeEach
    void setUp() {
        consumer = new KafkaConsumerService(
                priceStore, positionTickService, limitOrderMatchingService, new ObjectMapper(), clock);
    }

    @Test
    void 메시지_키의_종목으로_현재가_저장_포지션_갱신_지정가_체결을_차례로_한다() {
        when(positionTickService.findUserIdsWithOpenPosition(Market.BTC)).thenReturn(List.of(1L, 2L));

        consumer.consumePrice(new ConsumerRecord<>("mockbit", 0, 0L, "BTC", "100000000"));

        InOrder order = inOrder(priceStore, positionTickService, limitOrderMatchingService);
        order.verify(priceStore).save(Market.BTC, PRICE, NOW);
        order.verify(positionTickService).handleTick(1L, Market.BTC, PRICE);
        order.verify(positionTickService).handleTick(2L, Market.BTC, PRICE);
        order.verify(limitOrderMatchingService).matchAndFill(Market.BTC, PRICE);
    }

    @Test
    void 키가_없거나_예전_키인_시세는_기본_종목의_시세다() {
        consumer.handlePrice(null, "100000000");
        consumer.handlePrice("current-price", "100000000");

        verify(priceStore, org.mockito.Mockito.times(2)).save(Market.DEFAULT, PRICE, NOW);
    }

    @Test
    void 지원하지_않는_종목의_시세는_다른_종목의_시세로_쓰지_않고_버린다() {
        consumer.handlePrice("NOPE", "100000000");

        verifyNoInteractions(priceStore, positionTickService, limitOrderMatchingService);
    }

    @Test
    void 숫자가_아닌_시세는_버린다() {
        consumer.handlePrice("BTC", "not-a-number");
        consumer.handlePrice("BTC", null);

        verifyNoInteractions(priceStore, positionTickService, limitOrderMatchingService);
    }

    @Test
    void 한_사용자의_포지션_갱신이_실패해도_나머지와_지정가_체결은_진행한다() {
        when(positionTickService.findUserIdsWithOpenPosition(Market.BTC)).thenReturn(List.of(1L, 2L));
        doThrow(new IllegalStateException("boom")).when(positionTickService).handleTick(1L, Market.BTC, PRICE);

        consumer.handlePrice("BTC", "100000000");

        verify(positionTickService).handleTick(2L, Market.BTC, PRICE);
        verify(limitOrderMatchingService).matchAndFill(any(), any());
    }

    @Test
    void 시세_메시지가_토픽에_올라온_시각을_현재가를_받은_시각으로_저장한다() {
        long sentAt = NOW.minusSeconds(3).toEpochMilli();
        ConsumerRecord<String, String> record = new ConsumerRecord<>(
                "mockbit", 0, 0L, sentAt, org.apache.kafka.common.record.TimestampType.CREATE_TIME,
                0, 0, "BTC", "100000000",
                new org.apache.kafka.common.header.internals.RecordHeaders(), java.util.Optional.empty());

        consumer.consumePrice(record);

        // 밀려 있던 시세를 지금 받은 것처럼 저장하면 오래된 가격이 새것으로 보인다.
        verify(priceStore).save(Market.BTC, PRICE, NOW.minusSeconds(3));
    }
}
