package com.example.mockbit.order;

import com.example.mockbit.account.domain.ClosedPosition;
import com.example.mockbit.market.domain.Market;
import com.example.mockbit.order.application.response.TradeAppResponse;
import com.example.mockbit.order.domain.OrderResult;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class TradeAppResponseTest {

    private static final String ORDERED_AT = "2026-12-30T00:00:00Z";

    private OrderResult result(String price, String orderPrice, int leverage, String position, String sellOrBuy) {
        return new OrderResult(1L, Market.BTC, price, ORDERED_AT, price, orderPrice, leverage, position, sellOrBuy);
    }

    @Test
    void 진입_기록은_수량_증거금_레버리지를_보여_주고_실현_손익은_없다() {
        OrderResult entry = result("100000000", "1000000", 10, "LONG", "BUY");
        entry.recordOpen(OrderResult.MARKET, new BigDecimal("0.10000000"), new BigDecimal("1000000"));

        TradeAppResponse response = TradeAppResponse.of(entry);

        assertThat(response.orderType()).isEqualTo("MARKET");
        assertThat(response.sellOrBuy()).isEqualTo("BUY");
        assertThat(response.position()).isEqualTo("LONG");
        assertThat(response.price()).isEqualTo("100000000");
        assertThat(response.quantity()).isEqualTo("0.10000000");
        assertThat(response.margin()).isEqualTo("1000000");
        assertThat(response.leverage()).isEqualTo(10);
        assertThat(response.realizedProfit()).isNull();
    }

    @Test
    void 매도_기록은_실현_손익을_원_단위로_보여_주고_레버리지는_없다() {
        OrderResult exit = result("95000000", "9500000", 0, "LONG", "SELL");
        exit.recordClose(OrderResult.LIMIT, new ClosedPosition(Market.BTC, 
                "LONG", new BigDecimal("0.10000000"), new BigDecimal("1000000.4"), new BigDecimal("499999.9")));

        TradeAppResponse response = TradeAppResponse.of(exit);

        assertThat(response.orderType()).isEqualTo("LIMIT");
        assertThat(response.sellOrBuy()).isEqualTo("SELL");
        assertThat(response.quantity()).isEqualTo("0.10000000");
        assertThat(response.margin()).isEqualTo("1000000");
        assertThat(response.leverage()).isNull();
        assertThat(response.realizedProfit()).isEqualTo("-500001"); // 499,999.9 - 1,000,000.4 = -500,000.5
    }

    @Test
    void 강제_청산_기록은_증거금_전부가_손실이다() {
        OrderResult liquidation = result("90000000", "NONE", 0, "LONG", "SELL");
        liquidation.recordClose(OrderResult.LIQUIDATION, new ClosedPosition(Market.BTC, 
                "LONG", new BigDecimal("0.1"), new BigDecimal("1000000"), BigDecimal.ZERO));

        TradeAppResponse response = TradeAppResponse.of(liquidation);

        assertThat(response.orderType()).isEqualTo("LIQUIDATION");
        assertThat(response.margin()).isEqualTo("1000000");
        assertThat(response.realizedProfit()).isEqualTo("-1000000");
    }

    @Test
    void 체결_시각은_저장된_시각을_쓰고_없으면_주문_시각을_쓴다() {
        OrderResult saved = result("100000000", "1000000", 10, "LONG", "BUY");
        ReflectionTestUtils.setField(saved, "createdAt", Instant.parse("2026-12-30T01:02:03Z"));
        OrderResult notSaved = result("100000000", "1000000", 10, "LONG", "BUY");

        assertThat(TradeAppResponse.of(saved).executedAt()).isEqualTo("2026-12-30T01:02:03Z");
        assertThat(TradeAppResponse.of(notSaved).executedAt()).isEqualTo(ORDERED_AT);
    }

    @Test
    void 수량과_손익이_기록되지_않은_예전_진입_기록은_주문_금액을_증거금으로_보여_준다() {
        TradeAppResponse response = TradeAppResponse.of(result("100000000", "1000000", 10, "Long", "Buy"));

        assertThat(response.orderType()).isNull();
        assertThat(response.sellOrBuy()).isEqualTo("BUY");
        assertThat(response.position()).isEqualTo("LONG");
        assertThat(response.quantity()).isNull();
        assertThat(response.margin()).isEqualTo("1000000");
        assertThat(response.leverage()).isEqualTo(10);
        assertThat(response.realizedProfit()).isNull();
    }

    @Test
    void 예전_매도와_청산_기록은_알_수_없는_값을_비워_두되_청산은_구분한다() {
        // 예전 매도 기록의 주문 금액은 수량 × 가격이라 증거금이 아니다
        TradeAppResponse sell = TradeAppResponse.of(result("100000000", "10000000", 0, "LONG", "SELL"));
        TradeAppResponse liquidation = TradeAppResponse.of(result("90000000", "NONE", 0, "NONE", "SELL"));

        assertThat(sell.orderType()).isNull();
        assertThat(sell.margin()).isNull();
        assertThat(sell.quantity()).isNull();
        assertThat(sell.realizedProfit()).isNull();
        assertThat(sell.leverage()).isNull();
        assertThat(liquidation.orderType()).isEqualTo("LIQUIDATION");
        assertThat(liquidation.position()).isEqualTo("NONE");
        assertThat(liquidation.margin()).isNull();
        assertThat(liquidation.realizedProfit()).isNull();
    }

    @Test
    void 주문_금액을_읽을_수_없는_예전_진입_기록도_조회된다() {
        TradeAppResponse response = TradeAppResponse.of(result("100000000", "abc", 10, "LONG", "BUY"));

        assertThat(response.margin()).isNull();
    }
}
