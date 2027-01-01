package com.example.mockbit.account.domain;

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
import java.time.Instant;

/**
 * 포지션을 닫을 때마다 남기는 실현 손익 기록. 리더보드가 기간별로 합산한다.
 */
@Entity
@Getter
@Table(name = "realized_profits", indexes = @Index(name = "idx_realized_profits_closed_at", columnList = "closed_at, user_id"))
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RealizedProfit {

    public static final String SELL = "SELL";
    public static final String LIQUIDATION = "LIQUIDATION";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    /** 종목. 종목 구분이 생기기 전 기록은 기본값(BTC)으로 채워진다. */
    @Enumerated(EnumType.STRING)
    @Column(name = "symbol", nullable = false, columnDefinition = "varchar(20) not null default 'BTC'")
    private Market market;

    @Column(nullable = false, precision = 20, scale = 8)
    private BigDecimal profitAmount;

    /** 닫은 수량에 묶여 있던 증거금 */
    @Column(nullable = false, precision = 20, scale = 8)
    private BigDecimal margin;

    @Column(nullable = false, length = 10)
    private String position;

    /** SELL(매도 체결) 또는 LIQUIDATION(강제 청산) */
    @Column(nullable = false, length = 20)
    private String reason;

    @Column(name = "closed_at", nullable = false)
    private Instant closedAt;

    private RealizedProfit(Long userId, ClosedPosition closed, String reason, Instant closedAt) {
        this.userId = userId;
        this.market = closed.market();
        this.profitAmount = closed.realizedProfit();
        this.margin = closed.margin();
        this.position = closed.side();
        this.reason = reason;
        this.closedAt = closedAt;
    }

    public static RealizedProfit ofSell(Long userId, ClosedPosition closed, Instant closedAt) {
        return new RealizedProfit(userId, closed, SELL, closedAt);
    }

    public static RealizedProfit ofLiquidation(Long userId, ClosedPosition closed, Instant closedAt) {
        return new RealizedProfit(userId, closed, LIQUIDATION, closedAt);
    }
}
