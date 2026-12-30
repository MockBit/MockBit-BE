package com.example.mockbit.order.domain;

import com.example.mockbit.account.domain.ClosedPosition;
import com.example.mockbit.common.domain.BaseEntity;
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

    private String orderedAt; // 주문 시간
    private String btcPrice; // 주문 당시 BTC 가격 -> 110,000,000
    private String orderPrice; // 주문 금액 (레버리지 적용 X) -> 1,000,000
    private int leverage; // 레버리지 -> 30
    private String position; // 숏 혹은 롱 -> Long
    private String sellOrBuy; // 구매 혹은 판매 여부 -> Buy

    // 아래 네 값은 매매기록 조회용이다. 이 값들이 생기기 전에 체결된 기록에는 없다(null).
    @Column(length = 20)
    private String orderType; // MARKET, LIMIT, LIQUIDATION, TAKE_PROFIT, STOP_LOSS

    @Column(precision = 18, scale = 8)
    private BigDecimal btcAmount; // 체결 수량

    @Column(precision = 20, scale = 8)
    private BigDecimal margin; // 진입: 넣은 증거금 / 매도·청산: 닫은 수량에 묶여 있던 증거금

    @Column(precision = 20, scale = 8)
    private BigDecimal realizedProfit; // 매도·청산의 실현 손익. 진입에는 없다.

    public OrderResult(Long userId, String price, String orderedAt, String btcPrice, String orderPrice, int leverage, String position, String sellOrBuy) {
        this.userId = userId;
        this.price = price;
        this.orderedAt = orderedAt;
        this.btcPrice = btcPrice;
        this.orderPrice = orderPrice;
        this.leverage = leverage;
        this.position = position;
        this.sellOrBuy = sellOrBuy;
    }

    public static OrderResult fromOrder(Order order) {
        return new OrderResult(
                order.getUserId(),
                order.getPrice(),
                order.getOrderedAt(),
                order.getBtcPrice(),
                order.getOrderPrice(),
                order.getLeverage(),
                order.getPosition(),
                order.getSellOrBuy()
        );
    }

    /** 진입 체결 내용을 남긴다. */
    public void recordOpen(String orderType, BigDecimal btcAmount, BigDecimal margin) {
        this.orderType = orderType;
        this.btcAmount = btcAmount;
        this.margin = margin;
        this.realizedProfit = null;
    }

    /** 매도·강제 청산 체결 내용을 남긴다. */
    public void recordClose(String orderType, ClosedPosition closed) {
        this.orderType = orderType;
        this.btcAmount = closed.btcAmount();
        this.margin = closed.margin();
        this.realizedProfit = closed.realizedProfit();
    }
}
