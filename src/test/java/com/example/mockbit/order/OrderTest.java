package com.example.mockbit.order;

import com.example.mockbit.order.domain.Order;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

class OrderTest {

    private static Order orderAt(String limitPrice, String priceAtOrder) {
        return Order.builder().id("1").price(limitPrice).btcPrice(priceAtOrder).build();
    }

    @Test
    void 시세보다_낮게_건_주문은_시세가_주문가_이하로_내려오면_체결_대상이다() {
        Order order = orderAt("95000000", "100000000");

        assertThat(order.isReachedBy(new BigDecimal("97000000"))).isFalse();
        assertThat(order.isReachedBy(new BigDecimal("95000000"))).isTrue();
        assertThat(order.isReachedBy(new BigDecimal("94000000"))).isTrue(); // 주문가를 건너뛴 경우
    }

    @Test
    void 시세보다_높게_건_주문은_시세가_주문가_이상으로_올라오면_체결_대상이다() {
        Order order = orderAt("110000000", "100000000");

        assertThat(order.isReachedBy(new BigDecimal("105000000"))).isFalse();
        assertThat(order.isReachedBy(new BigDecimal("110000000"))).isTrue();
        assertThat(order.isReachedBy(new BigDecimal("112000000"))).isTrue();
    }

    @Test
    void 가격_문자열의_표기가_달라도_숫자로_비교한다() {
        Order order = orderAt("95000000", "1.0E8");

        assertThat(order.isReachedBy(new BigDecimal("9.5E7"))).isTrue();
        assertThat(order.isReachedBy(new BigDecimal("95000000.0"))).isTrue();
    }

    @Test
    void 주문_당시_시세를_모르면_시세가_주문가와_같을_때만_체결_대상이다() {
        Order order = orderAt("95000000", null);

        assertThat(order.isReachedBy(new BigDecimal("94000000"))).isFalse();
        assertThat(order.isReachedBy(new BigDecimal("95000000"))).isTrue();
    }

    @Test
    void 주문_가격을_읽을_수_없는_주문은_체결_대상이_아니다() {
        assertThat(orderAt("abc", "100000000").isReachedBy(new BigDecimal("95000000"))).isFalse();
        assertThat(orderAt(null, "100000000").isReachedBy(new BigDecimal("95000000"))).isFalse();
    }

    @Test
    void 매도_수량이_없는_주문은_주문_금액과_주문가로_수량을_계산한다() {
        Order withAmount = Order.builder().price("110000000").orderPrice("11000000").btcAmount("0.1").build();
        Order withoutAmount = Order.builder().price("110000000").orderPrice("11000000").build();

        assertThat(withAmount.getSellAmount()).isEqualByComparingTo("0.1");
        assertThat(withoutAmount.getSellAmount()).isEqualByComparingTo("0.1");
    }

    @Test
    void JSON으로_저장했다가_읽어도_같은_주문이고_계산용_값은_저장되지_않는다() throws Exception {
        ObjectMapper objectMapper = new ObjectMapper();
        Order order = Order.builder()
                .id("7").price("110000000").userId(1L).orderedAt("2025-01-01T00:00:00Z")
                .btcPrice("100000000").orderPrice("11000000").leverage(1)
                .position("LONG").sellOrBuy("SELL").btcAmount("0.1")
                .build();

        String json = objectMapper.writeValueAsString(order);

        assertThat(json).doesNotContain("limitPrice", "margin", "sellAmount", "\"buy\"", "\"sell\"");
        assertThat(objectMapper.readValue(json, Order.class)).isEqualTo(order);
    }

    @Test
    void 이전_형식으로_저장된_주문도_읽을_수_있다() throws Exception {
        String legacyJson = """
                {"id":"3","price":"95000000","userId":1,"orderedAt":"2025-01-01T00:00:00Z",
                 "btcPrice":"100000000","orderPrice":"1000000","leverage":10,"position":"Long","sellOrBuy":"Buy"}
                """;

        Order order = new ObjectMapper().readValue(legacyJson, Order.class);

        assertThat(order.isBuy()).isTrue();
        assertThat(order.getBtcAmount()).isNull();
        assertThat(order.getMargin()).isEqualByComparingTo("1000000");
    }
}
