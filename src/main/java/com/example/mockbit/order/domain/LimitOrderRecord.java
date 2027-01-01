package com.example.mockbit.order.domain;

import com.example.mockbit.common.domain.BaseEntity;
import com.example.mockbit.market.domain.Market;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.format.DateTimeParseException;

/**
 * 미체결 지정가 주문의 저장 형태. 이 테이블에 남아 있는 행만 유효한 미체결 주문이다.
 * 증거금 차감·체결·취소와 같은 트랜잭션에서 쓰고 지우므로, 중간에 서버가 멈춰도 주문과 잔고가 어긋나지 않는다.
 */
@Entity
@Getter
@Table(name = "limit_orders", indexes = @Index(name = "idx_limit_orders_user_id", columnList = "user_id"))
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class LimitOrderRecord extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 예전 Redis 저장소에서 옮겨 온 주문의 식별값. 같은 주문을 두 번 옮기지 않기 위한 것이다. */
    @Column(unique = true, length = 100)
    private String legacyKey;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    /** 종목. 종목 구분이 생기기 전 주문은 기본값(BTC)으로 채워진다. */
    @Enumerated(EnumType.STRING)
    @Column(name = "symbol", nullable = false, columnDefinition = "varchar(20) not null default 'BTC'")
    private Market market;

    @Column(nullable = false, precision = 20, scale = 8)
    private BigDecimal limitPrice;

    /** 주문 당시 시세. 체결 방향(위에서 닿는지 아래에서 닿는지)을 정한다. */
    @Column(precision = 20, scale = 8)
    private BigDecimal priceAtOrder;

    /** 매수: 증거금 / 매도: 수량 × 주문 가격 */
    @Column(nullable = false, precision = 20, scale = 8)
    private BigDecimal orderPrice;

    @Column(nullable = false)
    private int leverage;

    @Column(nullable = false, length = 10)
    private String position;

    @Column(nullable = false, length = 10)
    private String sellOrBuy;

    /** 매도 수량. 매도 주문에만 있다. 컬럼 이름은 종목 구분이 생기기 전의 것을 그대로 쓴다. */
    @Column(name = "btc_amount", precision = 18, scale = 8)
    private BigDecimal quantity;

    @Column(nullable = false)
    private Instant orderedAt;

    public static LimitOrderRecord from(Order order) {
        return from(order, null);
    }

    public static LimitOrderRecord from(Order order, String legacyKey) {
        LimitOrderRecord record = new LimitOrderRecord();
        record.legacyKey = legacyKey;
        record.userId = order.getUserId();
        record.market = order.getMarket();
        record.limitPrice = new BigDecimal(order.getPrice());
        record.priceAtOrder = decimalOrNull(order.getMarketPrice());
        record.orderPrice = new BigDecimal(order.getOrderPrice());
        record.leverage = order.getLeverage();
        record.position = order.getPosition();
        record.sellOrBuy = order.getSellOrBuy();
        record.quantity = decimalOrNull(order.getQuantity());
        record.orderedAt = instantOrNow(order.getOrderedAt());
        return record;
    }

    public Order toOrder() {
        return Order.builder()
                .id(String.valueOf(id))
                .userId(userId)
                .symbol(market.symbol())
                .price(plain(limitPrice))
                .marketPrice(priceAtOrder == null ? null : plain(priceAtOrder))
                .orderPrice(plain(orderPrice))
                .leverage(leverage)
                .position(position)
                .sellOrBuy(sellOrBuy)
                .quantity(quantity == null ? null : quantity.setScale(8, RoundingMode.HALF_UP).toPlainString())
                .orderedAt(orderedAt.toString())
                .build();
    }

    private static String plain(BigDecimal value) {
        BigDecimal stripped = value.stripTrailingZeros();
        return (stripped.scale() < 0 ? stripped.setScale(0) : stripped).toPlainString();
    }

    private static BigDecimal decimalOrNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return new BigDecimal(value.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static Instant instantOrNow(String value) {
        try {
            return value == null ? Instant.now() : Instant.parse(value);
        } catch (DateTimeParseException e) {
            return Instant.now();
        }
    }
}
