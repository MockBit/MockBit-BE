package com.example.mockbit.order;

import com.example.mockbit.order.domain.LimitOrderRecord;
import com.example.mockbit.order.domain.Order;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class LimitOrderRecordTest {

    private Order buyOrder() {
        return Order.builder()
                .userId(1L).price("95000000").marketPrice("100000000").orderPrice("1000000")
                .leverage(10).position("LONG").sellOrBuy("BUY").orderedAt("2026-12-31T00:30:00Z")
                .build();
    }

    @Test
    void 매수_주문을_DB_형태로_바꿨다가_되돌려도_체결에_쓰는_값이_그대로다() {
        LimitOrderRecord record = LimitOrderRecord.from(buyOrder());
        ReflectionTestUtils.setField(record, "id", 42L);

        Order restored = record.toOrder();

        assertThat(restored.getId()).isEqualTo("42");
        assertThat(restored.getUserId()).isEqualTo(1L);
        assertThat(restored.getPrice()).isEqualTo("95000000");
        assertThat(restored.getMarketPrice()).isEqualTo("100000000");
        assertThat(restored.getOrderPrice()).isEqualTo("1000000");
        assertThat(restored.getLeverage()).isEqualTo(10);
        assertThat(restored.getPosition()).isEqualTo("LONG");
        assertThat(restored.isBuy()).isTrue();
        assertThat(restored.getQuantity()).isNull();
        assertThat(restored.getOrderedAt()).isEqualTo("2026-12-31T00:30:00Z");
        assertThat(restored.getLimitPrice()).isEqualByComparingTo("95000000");
        assertThat(restored.getMargin()).isEqualByComparingTo("1000000");
    }

    @Test
    void 매도_주문은_수량까지_보존한다() {
        Order sell = Order.builder()
                .userId(1L).price("110000000").marketPrice("100000000").orderPrice("11000000")
                .leverage(1).position("LONG").sellOrBuy("SELL").quantity("0.1")
                .orderedAt("2026-12-31T00:30:00Z").build();
        LimitOrderRecord record = LimitOrderRecord.from(sell);
        ReflectionTestUtils.setField(record, "id", 7L);

        Order restored = record.toOrder();

        assertThat(restored.isSell()).isTrue();
        assertThat(restored.getSellAmount()).isEqualByComparingTo("0.1");
        assertThat(record.getQuantity()).isEqualByComparingTo("0.1");
    }

    @Test
    void 금액과_시각은_숫자와_시각_타입으로_저장한다() {
        LimitOrderRecord record = LimitOrderRecord.from(buyOrder());

        assertThat(record.getLimitPrice()).isEqualByComparingTo("95000000");
        assertThat(record.getPriceAtOrder()).isEqualByComparingTo("100000000");
        assertThat(record.getOrderPrice()).isEqualByComparingTo("1000000");
        assertThat(record.getOrderedAt()).isEqualTo(Instant.parse("2026-12-31T00:30:00Z"));
        assertThat(record.getLegacyKey()).isNull();
    }

    @Test
    void 소수가_있는_주문가도_잃지_않는다() {
        Order order = buyOrder();
        order.setPrice("95000000.5");
        LimitOrderRecord record = LimitOrderRecord.from(order);
        ReflectionTestUtils.setField(record, "id", 1L);

        assertThat(record.toOrder().getPrice()).isEqualTo("95000000.5");
    }

    @Test
    void 주문_당시_시세나_주문_시각이_없던_예전_주문도_옮길_수_있다() {
        Order legacy = buyOrder();
        legacy.setMarketPrice(null);
        legacy.setOrderedAt("알 수 없음");

        LimitOrderRecord record = LimitOrderRecord.from(legacy, "redis:3:알 수 없음");
        ReflectionTestUtils.setField(record, "id", 9L);

        assertThat(record.getPriceAtOrder()).isNull();
        assertThat(record.getOrderedAt()).isNotNull();
        assertThat(record.getLegacyKey()).isEqualTo("redis:3:알 수 없음");
        assertThat(record.toOrder().getMarketPrice()).isNull();
    }
}
