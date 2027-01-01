package com.example.mockbit.order.domain;

import com.example.mockbit.market.domain.Market;
import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * 미체결 지정가 주문. 저장소(LimitOrderRepository)와 Kafka 메시지에서 이 형태로 주고받는다.
 * 종목 구분이 생기기 전의 JSON(btcPrice, btcAmount, symbol 없음)도 읽을 수 있다.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class Order implements Serializable {

    public static final String BUY = "BUY";
    public static final String SELL = "SELL";

    private String id; // 주문 ID
    private String symbol; // 종목 기호 -> BTC (없으면 기본 종목)
    private String price; // 주문 가격 -> 100,000,000
    private Long userId; // 주문자 ID -> 123

    private String orderedAt; // 주문 시간
    @JsonAlias("btcPrice")
    private String marketPrice; // 주문 당시 시세 -> 110,000,000
    private String orderPrice; // 주문 금액 (레버리지 적용 X) -> 1,000,000
    private int leverage; // 레버리지 -> 30
    private String position; // 숏 혹은 롱 -> Long
    private String sellOrBuy; // 구매 혹은 판매 여부 -> Buy
    @JsonAlias("btcAmount")
    private String quantity; // 매도 수량 (매도 주문에만 있음) -> 0.01

    /** 종목 기호가 없는 예전 주문은 기본 종목이다. 지원하지 않는 기호면 예외다. */
    @JsonIgnore
    public Market getMarket() {
        return Market.from(symbol);
    }

    @JsonIgnore
    public boolean isBuy() {
        return BUY.equalsIgnoreCase(sellOrBuy);
    }

    @JsonIgnore
    public boolean isSell() {
        return SELL.equalsIgnoreCase(sellOrBuy);
    }

    @JsonIgnore
    public BigDecimal getLimitPrice() {
        return new BigDecimal(price);
    }

    @JsonIgnore
    public BigDecimal getMargin() {
        return new BigDecimal(orderPrice);
    }

    /**
     * 매도 수량. 수량이 기록되지 않은 주문은 주문 금액 / 주문 가격으로 계산한다.
     */
    @JsonIgnore
    public BigDecimal getSellAmount() {
        if (quantity != null && !quantity.isBlank()) {
            return new BigDecimal(quantity);
        }
        return getMargin().divide(getLimitPrice(), 8, RoundingMode.HALF_UP);
    }

    /**
     * 주문 당시 가격에서 출발한 시세가 주문 가격에 닿았거나 지나쳤는지 판단한다.
     * 주문 당시 가격을 알 수 없으면 시세가 주문 가격과 같을 때만 체결 대상으로 본다.
     * 주문 가격을 읽을 수 없는 주문은 체결 대상이 아니다.
     */
    public boolean isReachedBy(BigDecimal currentPrice) {
        BigDecimal limitPrice = parseOrNull(price);
        if (limitPrice == null) {
            return false;
        }
        BigDecimal priceAtOrder = parseOrNull(marketPrice);
        if (priceAtOrder == null) {
            return currentPrice.compareTo(limitPrice) == 0;
        }
        boolean reachedFromAbove = limitPrice.compareTo(priceAtOrder) <= 0 && currentPrice.compareTo(limitPrice) <= 0;
        boolean reachedFromBelow = limitPrice.compareTo(priceAtOrder) >= 0 && currentPrice.compareTo(limitPrice) >= 0;
        return reachedFromAbove || reachedFromBelow;
    }

    private static BigDecimal parseOrNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return new BigDecimal(value);
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
