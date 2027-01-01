package com.example.mockbit.order.domain;

import com.example.mockbit.account.domain.ClosedPosition;
import com.example.mockbit.common.domain.BaseEntity;
import com.example.mockbit.market.domain.Market;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Entity
@Getter
@Table(name = "order_results", indexes = @Index(name = "idx_order_results_user_id", columnList = "user_id"))
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class OrderResult extends BaseEntity {

    public static final String MARKET = "MARKET";
    public static final String LIMIT = "LIMIT";
    public static final String LIQUIDATION = "LIQUIDATION";
    public static final String TAKE_PROFIT = "TAKE_PROFIT";
    public static final String STOP_LOSS = "STOP_LOSS";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String price; // 주문 가격 -> 100,000,000
    @Column(name = "user_id")
    private Long userId; // 주문자 ID -> 123

    /** 종목. 종목 구분이 생기기 전 기록은 기본값(BTC)으로 채워진다. */
    @Enumerated(EnumType.STRING)
    @Column(name = "symbol", nullable = false, columnDefinition = "varchar(20) not null default 'BTC'")
    private Market market;


    private String orderedAt; // 주문 시간
    @Column(name = "btc_price")
    private String marketPrice; // 주문 당시 시세 -> 110,000,000 (컬럼 이름은 예전 것을 그대로 쓴다)
    private String orderPrice; // 주문 금액 (레버리지 적용 X) -> 1,000,000
    private int leverage; // 레버리지 -> 30
    private String position; // 숏 혹은 롱 -> Long
    private String sellOrBuy; // 구매 혹은 판매 여부 -> Buy

    // 아래 네 값은 매매기록 조회용이다. 이 값들이 생기기 전에 체결된 기록에는 없다(null).
    @Column(length = 20)
    private String orderType; // MARKET, LIMIT, LIQUIDATION, TAKE_PROFIT, STOP_LOSS

    @Column(name = "btc_amount", precision = 18, scale = 8)
    private BigDecimal quantity; // 체결 수량 (컬럼 이름은 예전 것을 그대로 쓴다)

    @Column(precision = 20, scale = 8)
    private BigDecimal margin; // 진입: 넣은 증거금 / 매도·청산: 닫은 수량에 묶여 있던 증거금

    @Column(precision = 20, scale = 8)
    private BigDecimal realizedProfit; // 매도·청산의 실현 손익. 진입에는 없다.

    public OrderResult(Long userId, Market market, String price, String orderedAt, String marketPrice, String orderPrice, int leverage, String position, String sellOrBuy) {
        this.userId = userId;
        this.market = market;
        this.price = price;
        this.orderedAt = orderedAt;
        this.marketPrice = marketPrice;
        this.orderPrice = orderPrice;
        this.leverage = leverage;
        this.position = position;
        this.sellOrBuy = sellOrBuy;
    }

    public static OrderResult fromOrder(Order order) {
        return new OrderResult(
                order.getUserId(),
                order.getMarket(),
                order.getPrice(),
                order.getOrderedAt(),
                order.getMarketPrice(),
                order.getOrderPrice(),
                order.getLeverage(),
                order.getPosition(),
                order.getSellOrBuy()
        );
    }

    /** 진입 체결 내용을 남긴다. */
    public void recordOpen(String orderType, BigDecimal quantity, BigDecimal margin) {
        this.orderType = orderType;
        this.quantity = quantity;
        this.margin = margin;
        this.realizedProfit = null;
    }

    /** 매도·강제 청산 체결 내용을 남긴다. */
    public void recordClose(String orderType, ClosedPosition closed) {
        this.orderType = orderType;
        this.quantity = closed.quantity();
        this.margin = closed.margin();
        this.realizedProfit = closed.realizedProfit();
    }
}
