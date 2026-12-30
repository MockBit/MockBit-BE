package com.example.mockbit.order;

import com.example.mockbit.order.application.PendingLimitOrderBook;
import com.example.mockbit.order.domain.Order;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PendingLimitOrderBookTest {

    private PendingLimitOrderBook orderBook;

    @BeforeEach
    void setUp() {
        orderBook = new PendingLimitOrderBook();
    }

    private static Order order(String id, String limitPrice) {
        return Order.builder().id(id).price(limitPrice).btcPrice("100000000").build();
    }

    @Test
    void 시세가_닿은_주문만_접수_순서대로_꺼낸다() {
        orderBook.add(order("1", "95000000"));
        orderBook.add(order("2", "90000000"));
        orderBook.add(order("3", "96000000"));

        List<Order> reached = orderBook.pollReached(new BigDecimal("94000000"));

        assertThat(reached).extracting(Order::getId).containsExactly("1", "3");
        assertThat(orderBook.size()).isEqualTo(1);
    }

    @Test
    void 한_번_꺼낸_주문은_다시_나오지_않는다() {
        orderBook.add(order("1", "95000000"));

        assertThat(orderBook.pollReached(new BigDecimal("95000000"))).hasSize(1);
        assertThat(orderBook.pollReached(new BigDecimal("95000000"))).isEmpty();
    }

    @Test
    void 같은_가격의_주문이_여러_건이어도_모두_꺼낸다() {
        orderBook.add(order("1", "95000000"));
        orderBook.add(order("2", "95000000"));
        orderBook.add(order("3", "95000000"));

        assertThat(orderBook.pollReached(new BigDecimal("95000000"))).hasSize(3);
        assertThat(orderBook.size()).isZero();
    }

    @Test
    void 취소된_주문은_체결_대상에서_빠진다() {
        orderBook.add(order("1", "95000000"));

        orderBook.remove("1");

        assertThat(orderBook.pollReached(new BigDecimal("95000000"))).isEmpty();
    }

    @Test
    void 같은_주문을_두_번_등록해도_한_건이다() {
        orderBook.add(order("1", "95000000"));
        orderBook.add(order("1", "95000000"));

        assertThat(orderBook.size()).isEqualTo(1);
    }
}
