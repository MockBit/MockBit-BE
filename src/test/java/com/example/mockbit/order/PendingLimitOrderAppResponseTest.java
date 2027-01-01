package com.example.mockbit.order;

import com.example.mockbit.order.application.response.PendingLimitOrderAppResponse;
import com.example.mockbit.order.domain.Order;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PendingLimitOrderAppResponseTest {

    @Test
    void 매도_주문은_수량을_함께_돌려준다() {
        Order sell = Order.builder()
                .id("7").userId(1L).price("110000000").marketPrice("100000000").orderPrice("11000000")
                .leverage(1).position("LONG").sellOrBuy("SELL").quantity("0.10000000")
                .build();

        PendingLimitOrderAppResponse response = PendingLimitOrderAppResponse.of(sell);

        assertThat(response.quantity()).isEqualTo("0.10000000");
        assertThat(response.orderPrice()).isEqualTo("11000000");
    }

    @Test
    void 매수_주문의_수량은_null이다() {
        Order buy = Order.builder()
                .id("8").userId(1L).price("95000000").marketPrice("100000000").orderPrice("1000000")
                .leverage(10).position("LONG").sellOrBuy("BUY")
                .build();

        PendingLimitOrderAppResponse response = PendingLimitOrderAppResponse.of(buy);

        assertThat(response.quantity()).isNull();
        assertThat(response.orderPrice()).isEqualTo("1000000");
        assertThat(response.leverage()).isEqualTo(10);
    }
}
