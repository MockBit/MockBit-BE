package com.example.mockbit.account.domain;

import com.example.mockbit.common.domain.BaseEntity;
import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.market.domain.Market;
import com.example.mockbit.user.domain.User;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * 한 사용자가 한 종목에 들고 있는 선물 포지션. 사용자·종목마다 한 행이고, 포지션이 없을 때는 수량이 0이다.
 */
@Entity
@Getter
@Table(
        name = "positions",
        uniqueConstraints = @UniqueConstraint(name = "uk_positions_user_symbol", columnNames = {"user_id", "symbol"})
)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Position extends BaseEntity {

    public static final String LONG = "LONG";
    public static final String SHORT = "SHORT";
    public static final String NONE = "NONE";

    private static final int SCALE = 8;
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    /** 종목. 종목이 늘어도 컬럼을 고칠 일이 없도록 DB에는 문자열로 둔다. */
    @Enumerated(EnumType.STRING)
    @Column(name = "symbol", nullable = false, columnDefinition = "varchar(20) not null")
    private Market market;

    /** 보유 수량 */
    @Column(nullable = false, precision = 28, scale = 8)
    private BigDecimal quantity;

    @Column(nullable = false, precision = 20, scale = 8)
    private BigDecimal avgEntryPrice;

    /** 실효 레버리지 = 진입 금액 합계 / 증거금 합계 */
    @Column(nullable = false, precision = 18, scale = 8)
    private BigDecimal avgLeverage;

    /** 방향. LONG, SHORT, 포지션이 없으면 NONE */
    @Column(nullable = false, length = 10)
    private String side;

    @Column(precision = 20, scale = 8)
    private BigDecimal liquidationPrice;

    /** 익절가. 시세가 닿으면 포지션 전량을 닫는다. 없으면 null. */
    @Column(precision = 20, scale = 8)
    private BigDecimal takeProfitPrice;

    /** 손절가. 시세가 닿으면 포지션 전량을 닫는다. 없으면 null. */
    @Column(precision = 20, scale = 8)
    private BigDecimal stopLossPrice;

    public Position(User user, Market market) {
        this.user = user;
        this.market = market;
        clear();
    }

    /**
     * 아직 한 번도 거래하지 않은 종목을 조회할 때 쓰는, 저장하지 않는 빈 포지션.
     */
    public static Position unopened(Market market) {
        return new Position(null, market);
    }

    /**
     * 포지션 진입(추가 매수). 증거금 × 레버리지만큼의 수량을 더하고 평단가·실효 레버리지·청산가를 갱신한다.
     *
     * @return 이번 진입으로 더해진 수량
     */
    public BigDecimal increase(String newSide, BigDecimal margin, BigDecimal entryPrice, int leverage) {
        if (isOppositeTo(newSide)) {
            throw new MockBitException(MockbitErrorCode.ALREADY_IN_POSITION);
        }

        BigDecimal added = margin.multiply(BigDecimal.valueOf(leverage))
                .divide(entryPrice, SCALE, RoundingMode.HALF_UP);
        if (added.signum() <= 0) {
            throw new MockBitException(MockbitErrorCode.INVALID_ORDER_VALUE);
        }

        BigDecimal totalNotional = quantity.multiply(avgEntryPrice).add(added.multiply(entryPrice));
        BigDecimal totalMargin = heldMargin().add(margin);

        this.quantity = quantity.add(added).setScale(SCALE, RoundingMode.HALF_UP);
        this.avgEntryPrice = totalNotional.divide(quantity, SCALE, RoundingMode.HALF_UP);
        this.avgLeverage = totalNotional.divide(totalMargin, SCALE, RoundingMode.HALF_UP);
        this.side = newSide;
        updateLiquidationPrice();

        return added;
    }

    /**
     * 포지션 줄이기(매도). 잔고로 돌려줄 금액은 해당 수량의 증거금 + 실현 손익이고, 0 미만이면 0이다.
     * 평단가·실효 레버리지·청산가는 남은 수량에 대해 그대로 유지된다.
     */
    public ClosedPosition reduce(BigDecimal closeQuantity, BigDecimal exitPrice) {
        if (closeQuantity.signum() <= 0) {
            throw new MockBitException(MockbitErrorCode.INVALID_ORDER_VALUE);
        }
        if (!hasEnough(closeQuantity)) {
            throw new MockBitException(MockbitErrorCode.NOT_ENOUGH_QUANTITY);
        }

        String closedSide = side;
        BigDecimal margin = closeQuantity.multiply(avgEntryPrice).divide(effectiveLeverage(), SCALE, RoundingMode.HALF_UP);
        BigDecimal settlement = margin.add(calculateProfit(closeQuantity, exitPrice))
                .max(BigDecimal.ZERO)
                .setScale(0, RoundingMode.HALF_UP);

        this.quantity = quantity.subtract(closeQuantity).setScale(SCALE, RoundingMode.HALF_UP);
        if (!hasPosition()) {
            clear();
        }

        return new ClosedPosition(market, closedSide, closeQuantity, margin, settlement);
    }

    /** 보유 수량 전체의 평가 손익 */
    public BigDecimal calculateProfit(BigDecimal currentPrice) {
        return calculateProfit(quantity, currentPrice);
    }

    /**
     * 청산가. 저장해 둔 값이 아니라 지금의 평단가·실효 레버리지로 계산하므로,
     * 유지 증거금 규칙이 생기기 전에 연 포지션에도 같은 규칙이 적용된다.
     */
    public BigDecimal getLiquidationPrice() {
        return computeLiquidationPrice();
    }

    public boolean isLiquidationTriggered(BigDecimal currentPrice) {
        BigDecimal price = computeLiquidationPrice();
        if (price == null) {
            return false;
        }
        return isLong() ? currentPrice.compareTo(price) <= 0 : currentPrice.compareTo(price) >= 0;
    }

    /**
     * 강제 청산. 포지션 전량을 청산 시세에 닫고, 손실을 뺀 뒤 남은 증거금이 있으면 돌려준다(수수료 없음).
     */
    public ClosedPosition executeLiquidation(BigDecimal exitPrice) {
        BigDecimal margin = heldMargin();
        BigDecimal settlement = margin.add(calculateProfit(exitPrice))
                .max(BigDecimal.ZERO)
                .setScale(0, RoundingMode.HALF_UP);

        ClosedPosition closed = new ClosedPosition(market, side, quantity, margin, settlement);
        clear();
        return closed;
    }

    /**
     * 증거금 비율(%) = 유지 증거금 / (증거금 + 평가 손익). 100이면 강제 청산 대상이다.
     */
    public BigDecimal marginRatio(BigDecimal currentPrice) {
        if (!hasPosition()) {
            return BigDecimal.ZERO;
        }
        BigDecimal maintenanceMargin = quantity.multiply(avgEntryPrice).multiply(MarginPolicy.MAINTENANCE_MARGIN_RATE);
        BigDecimal equity = heldMargin().add(calculateProfit(currentPrice));
        if (equity.signum() <= 0 || maintenanceMargin.compareTo(equity) >= 0) {
            return HUNDRED;
        }
        return maintenanceMargin.multiply(HUNDRED).divide(equity, 2, RoundingMode.HALF_UP);
    }

    /** 증거금 대비 수익률(%) */
    public BigDecimal returnOnMargin(BigDecimal currentPrice) {
        BigDecimal margin = heldMargin();
        if (margin.signum() <= 0) {
            return BigDecimal.ZERO;
        }
        return calculateProfit(currentPrice).multiply(HUNDRED).divide(margin, 2, RoundingMode.HALF_UP);
    }

    /**
     * 익절가·손절가를 통째로 바꾼다. null이면 해제한다.
     * 롱: 익절가 > 현재가, 청산가 < 손절가 < 현재가. 숏은 반대.
     */
    public void changeTakeProfitAndStopLoss(BigDecimal takeProfit, BigDecimal stopLoss, BigDecimal currentPrice) {
        if (!hasPosition()) {
            throw new MockBitException(MockbitErrorCode.NO_POSITION);
        }
        if (takeProfit != null) {
            validateTriggerPrice(takeProfit);
            boolean beyondCurrent = isLong() ? takeProfit.compareTo(currentPrice) > 0 : takeProfit.compareTo(currentPrice) < 0;
            if (!beyondCurrent) {
                throw new MockBitException(MockbitErrorCode.INVALID_TP_SL,
                        isLong() ? "익절가는 현재가보다 높아야 합니다." : "익절가는 현재가보다 낮아야 합니다.");
            }
        }
        if (stopLoss != null) {
            validateTriggerPrice(stopLoss);
            boolean beyondCurrent = isLong() ? stopLoss.compareTo(currentPrice) < 0 : stopLoss.compareTo(currentPrice) > 0;
            if (!beyondCurrent) {
                throw new MockBitException(MockbitErrorCode.INVALID_TP_SL,
                        isLong() ? "손절가는 현재가보다 낮아야 합니다." : "손절가는 현재가보다 높아야 합니다.");
            }
            BigDecimal liquidation = computeLiquidationPrice();
            boolean beforeLiquidation = isLong() ? stopLoss.compareTo(liquidation) > 0 : stopLoss.compareTo(liquidation) < 0;
            if (!beforeLiquidation) {
                throw new MockBitException(MockbitErrorCode.INVALID_TP_SL,
                        isLong() ? "손절가는 청산가보다 높아야 합니다." : "손절가는 청산가보다 낮아야 합니다.");
            }
        }
        this.takeProfitPrice = takeProfit;
        this.stopLossPrice = stopLoss;
    }

    public boolean isTakeProfitTriggered(BigDecimal currentPrice) {
        if (!hasPosition() || takeProfitPrice == null) {
            return false;
        }
        return isLong() ? currentPrice.compareTo(takeProfitPrice) >= 0 : currentPrice.compareTo(takeProfitPrice) <= 0;
    }

    public boolean isStopLossTriggered(BigDecimal currentPrice) {
        if (!hasPosition() || stopLossPrice == null) {
            return false;
        }
        return isLong() ? currentPrice.compareTo(stopLossPrice) <= 0 : currentPrice.compareTo(stopLossPrice) >= 0;
    }

    private void validateTriggerPrice(BigDecimal price) {
        if (price.signum() <= 0) {
            throw new MockBitException(MockbitErrorCode.INVALID_TP_SL, "가격은 0보다 커야 합니다.");
        }
    }

    public boolean hasPosition() {
        return quantity.signum() > 0;
    }

    public boolean isOppositeTo(String otherSide) {
        return hasPosition() && !side.equalsIgnoreCase(otherSide);
    }

    public boolean hasEnough(BigDecimal amount) {
        return quantity.compareTo(amount) >= 0;
    }

    private BigDecimal calculateProfit(BigDecimal amount, BigDecimal currentPrice) {
        BigDecimal priceDiff = isShort()
                ? avgEntryPrice.subtract(currentPrice)
                : currentPrice.subtract(avgEntryPrice);
        return amount.multiply(priceDiff);
    }

    /** 보유 포지션에 묶여 있는 증거금 */
    public BigDecimal heldMargin() {
        if (!hasPosition()) {
            return BigDecimal.ZERO;
        }
        return quantity.multiply(avgEntryPrice).divide(effectiveLeverage(), SCALE, RoundingMode.HALF_UP);
    }

    private BigDecimal effectiveLeverage() {
        return avgLeverage.signum() > 0 ? avgLeverage : BigDecimal.ONE;
    }

    private void updateLiquidationPrice() {
        this.liquidationPrice = computeLiquidationPrice();
    }

    /**
     * 롱: 평단가 × (1 - 1/레버리지 + 유지 증거금률), 숏: 평단가 × (1 + 1/레버리지 - 유지 증거금률).
     * 증거금 + 평가 손익이 유지 증거금과 같아지는 가격이다.
     */
    private BigDecimal computeLiquidationPrice() {
        if (!hasPosition() || (!isLong() && !isShort())) {
            return null;
        }
        BigDecimal distance = BigDecimal.ONE.divide(effectiveLeverage(), SCALE, RoundingMode.HALF_UP)
                .subtract(MarginPolicy.MAINTENANCE_MARGIN_RATE)
                .max(BigDecimal.ZERO);
        BigDecimal factor = isLong() ? BigDecimal.ONE.subtract(distance) : BigDecimal.ONE.add(distance);
        return avgEntryPrice.multiply(factor).setScale(SCALE, RoundingMode.HALF_UP);
    }

    private boolean isLong() {
        return LONG.equalsIgnoreCase(side);
    }

    private boolean isShort() {
        return SHORT.equalsIgnoreCase(side);
    }

    private void clear() {
        this.quantity = BigDecimal.ZERO.setScale(SCALE, RoundingMode.HALF_UP);
        this.avgEntryPrice = BigDecimal.ZERO.setScale(SCALE, RoundingMode.HALF_UP);
        this.avgLeverage = BigDecimal.ZERO.setScale(SCALE, RoundingMode.HALF_UP);
        this.side = NONE;
        this.liquidationPrice = null;
        this.takeProfitPrice = null;
        this.stopLossPrice = null;
    }
}
