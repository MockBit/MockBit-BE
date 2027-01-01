package com.example.mockbit.account;

import com.example.mockbit.account.domain.ClosedPosition;
import com.example.mockbit.account.domain.Position;
import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.market.domain.Market;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PositionTest {

    private static final BigDecimal MARGIN = new BigDecimal("1000000");
    private static final BigDecimal ENTRY_PRICE = new BigDecimal("100000000");

    private Position btc;

    @BeforeEach
    void setUp() {
        btc = new Position(null, Market.BTC);
    }

    @Test
    void 롱_진입_시_수량_평단가_레버리지_청산가가_계산된다() {
        btc.increase("LONG", MARGIN, ENTRY_PRICE, 10);

        assertThat(btc.getQuantity()).isEqualByComparingTo("0.1");
        assertThat(btc.getAvgEntryPrice()).isEqualByComparingTo("100000000");
        assertThat(btc.getAvgLeverage()).isEqualByComparingTo("10");
        assertThat(btc.getSide()).isEqualTo("LONG");
        assertThat(btc.getLiquidationPrice()).isEqualByComparingTo("90400000");
    }

    @Test
    void 숏_진입_시_청산가는_평단가보다_높다() {
        btc.increase("SHORT", MARGIN, ENTRY_PRICE, 10);

        assertThat(btc.getLiquidationPrice()).isEqualByComparingTo("109600000");
    }

    @Test
    void 레버리지가_다른_추가_진입은_증거금_기준_실효_레버리지로_합쳐진다() {
        btc.increase("LONG", MARGIN, ENTRY_PRICE, 10); // 진입 금액 1,000만 / 증거금 100만
        btc.increase("LONG", MARGIN, ENTRY_PRICE, 2);  // 진입 금액 200만 / 증거금 100만

        assertThat(btc.getQuantity()).isEqualByComparingTo("0.12");
        assertThat(btc.getAvgLeverage()).isEqualByComparingTo("6");
        // 같은 가격에 전량 매도하면 넣은 증거금 200만 원이 그대로 돌아온다.
        assertThat(btc.reduce(new BigDecimal("0.12"), ENTRY_PRICE).settlement()).isEqualByComparingTo("2000000");
    }

    @Test
    void 가격이_다른_추가_진입은_평단가가_가중평균된다() {
        btc.increase("LONG", MARGIN, new BigDecimal("100000000"), 10); // 0.1 BTC
        btc.increase("LONG", MARGIN, new BigDecimal("50000000"), 10);  // 0.2 BTC

        assertThat(btc.getQuantity()).isEqualByComparingTo("0.3");
        assertThat(btc.getAvgEntryPrice()).isEqualByComparingTo("66666666.66666667");
    }

    @Test
    void 반대_포지션으로는_진입할_수_없다() {
        btc.increase("LONG", MARGIN, ENTRY_PRICE, 10);

        assertThatThrownBy(() -> btc.increase("SHORT", MARGIN, ENTRY_PRICE, 10))
                .isInstanceOf(MockBitException.class)
                .extracting("errorCode").isEqualTo(MockbitErrorCode.ALREADY_IN_POSITION);
        assertThat(btc.getQuantity()).isEqualByComparingTo("0.1");
    }

    @Test
    void 포지션_표기의_대소문자가_달라도_같은_포지션으로_본다() {
        btc.increase("Long", MARGIN, ENTRY_PRICE, 10);
        btc.increase("LONG", MARGIN, ENTRY_PRICE, 10);

        assertThat(btc.getQuantity()).isEqualByComparingTo("0.2");
        assertThat(btc.getLiquidationPrice()).isEqualByComparingTo("90400000");
    }

    @Test
    void 롱은_가격이_오르면_증거금과_이익을_돌려받는다() {
        btc.increase("LONG", MARGIN, ENTRY_PRICE, 10);

        BigDecimal settlement = btc.reduce(new BigDecimal("0.1"), new BigDecimal("110000000")).settlement();

        assertThat(settlement).isEqualByComparingTo("2000000"); // 증거금 100만 + 이익 100만
    }

    @Test
    void 롱은_가격이_내리면_증거금에서_손실이_빠진다() {
        btc.increase("LONG", MARGIN, ENTRY_PRICE, 10);

        BigDecimal settlement = btc.reduce(new BigDecimal("0.1"), new BigDecimal("95000000")).settlement();

        assertThat(settlement).isEqualByComparingTo("500000"); // 증거금 100만 - 손실 50만
    }

    @Test
    void 숏은_가격이_내리면_이익이다() {
        btc.increase("SHORT", MARGIN, ENTRY_PRICE, 10);

        BigDecimal settlement = btc.reduce(new BigDecimal("0.1"), new BigDecimal("90000000")).settlement();

        assertThat(settlement).isEqualByComparingTo("2000000");
    }

    @Test
    void 손실이_증거금보다_커도_돌려받는_금액은_0_미만이_되지_않는다() {
        btc.increase("LONG", MARGIN, ENTRY_PRICE, 10);

        BigDecimal settlement = btc.reduce(new BigDecimal("0.1"), new BigDecimal("80000000")).settlement();

        assertThat(settlement).isEqualByComparingTo("0");
    }

    @Test
    void 일부만_매도하면_남은_수량의_평단가_레버리지_청산가는_그대로다() {
        btc.increase("LONG", MARGIN, ENTRY_PRICE, 10);

        BigDecimal settlement = btc.reduce(new BigDecimal("0.04"), new BigDecimal("110000000")).settlement();

        assertThat(settlement).isEqualByComparingTo("800000"); // 증거금 40만 + 이익 40만
        assertThat(btc.getQuantity()).isEqualByComparingTo("0.06");
        assertThat(btc.getAvgEntryPrice()).isEqualByComparingTo("100000000");
        assertThat(btc.getAvgLeverage()).isEqualByComparingTo("10");
        assertThat(btc.getLiquidationPrice()).isEqualByComparingTo("90400000");
        assertThat(btc.getSide()).isEqualTo("LONG");
    }

    @Test
    void 전량_매도하면_포지션이_초기화된다() {
        btc.increase("LONG", MARGIN, ENTRY_PRICE, 10);

        btc.reduce(new BigDecimal("0.1"), ENTRY_PRICE);

        assertThat(btc.hasPosition()).isFalse();
        assertThat(btc.getSide()).isEqualTo("NONE");
        assertThat(btc.getAvgEntryPrice()).isEqualByComparingTo("0");
        assertThat(btc.getLiquidationPrice()).isNull();
    }

    @Test
    void 보유_수량보다_많이_매도할_수_없다() {
        btc.increase("LONG", MARGIN, ENTRY_PRICE, 10);

        assertThatThrownBy(() -> btc.reduce(new BigDecimal("0.2"), ENTRY_PRICE))
                .isInstanceOf(MockBitException.class)
                .extracting("errorCode").isEqualTo(MockbitErrorCode.NOT_ENOUGH_QUANTITY);
    }

    @Test
    void 영_이하_수량은_매도할_수_없다() {
        btc.increase("LONG", MARGIN, ENTRY_PRICE, 10);

        assertThatThrownBy(() -> btc.reduce(new BigDecimal("-0.1"), ENTRY_PRICE))
                .isInstanceOf(MockBitException.class)
                .extracting("errorCode").isEqualTo(MockbitErrorCode.INVALID_ORDER_VALUE);
    }

    @Test
    void 롱은_청산가_이하에서_숏은_청산가_이상에서_청산된다() {
        btc.increase("LONG", MARGIN, ENTRY_PRICE, 10);
        assertThat(btc.isLiquidationTriggered(new BigDecimal("90400001"))).isFalse();
        assertThat(btc.isLiquidationTriggered(new BigDecimal("90400000"))).isTrue();

        Position shortBtc = new Position(null, Market.BTC);
        shortBtc.increase("SHORT", MARGIN, ENTRY_PRICE, 10);
        assertThat(shortBtc.isLiquidationTriggered(new BigDecimal("109599999"))).isFalse();
        assertThat(shortBtc.isLiquidationTriggered(new BigDecimal("109600000"))).isTrue();
    }

    @Test
    void 매도_결과에는_닫은_수량의_증거금과_실현_손익이_담긴다() {
        btc.increase("LONG", MARGIN, ENTRY_PRICE, 10);

        ClosedPosition closed = btc.reduce(new BigDecimal("0.04"), new BigDecimal("110000000"));

        assertThat(closed.side()).isEqualTo("LONG");
        assertThat(closed.quantity()).isEqualByComparingTo("0.04");
        assertThat(closed.margin()).isEqualByComparingTo("400000");
        assertThat(closed.realizedProfit()).isEqualByComparingTo("400000");
    }

    @Test
    void 손실이_증거금보다_크면_실현_손실은_증거금까지만_잡힌다() {
        btc.increase("LONG", MARGIN, ENTRY_PRICE, 10);

        ClosedPosition closed = btc.reduce(new BigDecimal("0.1"), new BigDecimal("80000000"));

        assertThat(closed.realizedProfit()).isEqualByComparingTo("-1000000");
    }

    @Test
    void 청산가에서_강제_청산되면_유지_증거금만큼은_돌려받는다() {
        btc.increase("SHORT", MARGIN, ENTRY_PRICE, 10);

        ClosedPosition closed = btc.executeLiquidation(new BigDecimal("109600000"));

        assertThat(closed.side()).isEqualTo("SHORT");
        assertThat(closed.quantity()).isEqualByComparingTo("0.1");
        assertThat(closed.margin()).isEqualByComparingTo("1000000");
        assertThat(closed.settlement()).isEqualByComparingTo("40000"); // 진입 금액 1,000만 × 0.4%
        assertThat(closed.realizedProfit()).isEqualByComparingTo("-960000");
        assertThat(btc.hasPosition()).isFalse();
        assertThat(btc.heldMargin()).isEqualByComparingTo("0");
    }

    @Test
    void 시세가_청산가를_크게_건너뛰면_증거금_전부가_손실이고_그_이상은_잃지_않는다() {
        btc.increase("LONG", MARGIN, ENTRY_PRICE, 10);

        ClosedPosition closed = btc.executeLiquidation(new BigDecimal("80000000"));

        assertThat(closed.settlement()).isEqualByComparingTo("0");
        assertThat(closed.realizedProfit()).isEqualByComparingTo("-1000000");
    }

    @Test
    void 레버리지_100배의_청산가는_진입가에서_0점6퍼센트_떨어진_곳이다() {
        btc.increase("LONG", MARGIN, ENTRY_PRICE, 100);

        assertThat(btc.getLiquidationPrice()).isEqualByComparingTo("99400000");
    }

    @Test
    void 증거금_비율은_청산가에_가까울수록_100에_가까워진다() {
        btc.increase("LONG", MARGIN, ENTRY_PRICE, 10); // 유지 증거금 4만

        assertThat(btc.marginRatio(ENTRY_PRICE)).isEqualByComparingTo("4");                    // 4만 / 100만
        assertThat(btc.marginRatio(new BigDecimal("95000000"))).isEqualByComparingTo("8");     // 4만 / 50만
        assertThat(btc.marginRatio(new BigDecimal("90400000"))).isEqualByComparingTo("100");   // 4만 / 4만
        assertThat(btc.marginRatio(new BigDecimal("80000000"))).isEqualByComparingTo("100");
        assertThat(new Position(null, Market.BTC).marginRatio(ENTRY_PRICE)).isEqualByComparingTo("0");
    }

    @Test
    void 증거금_대비_수익률은_레버리지만큼_커진다() {
        btc.increase("LONG", MARGIN, ENTRY_PRICE, 10);

        assertThat(btc.returnOnMargin(new BigDecimal("105000000"))).isEqualByComparingTo("50");
        assertThat(btc.returnOnMargin(new BigDecimal("98000000"))).isEqualByComparingTo("-20");
    }

    @Test
    void 롱의_익절가는_현재가보다_높고_손절가는_청산가와_현재가_사이여야_한다() {
        btc.increase("LONG", MARGIN, ENTRY_PRICE, 10); // 청산가 9,040만

        btc.changeTakeProfitAndStopLoss(new BigDecimal("110000000"), new BigDecimal("95000000"), ENTRY_PRICE);
        assertThat(btc.getTakeProfitPrice()).isEqualByComparingTo("110000000");
        assertThat(btc.getStopLossPrice()).isEqualByComparingTo("95000000");

        assertInvalidTpSl(() -> btc.changeTakeProfitAndStopLoss(new BigDecimal("100000000"), null, ENTRY_PRICE));
        assertInvalidTpSl(() -> btc.changeTakeProfitAndStopLoss(null, new BigDecimal("100000000"), ENTRY_PRICE));
        assertInvalidTpSl(() -> btc.changeTakeProfitAndStopLoss(null, new BigDecimal("90400000"), ENTRY_PRICE));
        assertInvalidTpSl(() -> btc.changeTakeProfitAndStopLoss(new BigDecimal("-1"), null, ENTRY_PRICE));

        // 거부된 요청은 기존 설정을 바꾸지 않는다
        assertThat(btc.getTakeProfitPrice()).isEqualByComparingTo("110000000");
        assertThat(btc.getStopLossPrice()).isEqualByComparingTo("95000000");
    }

    @Test
    void 숏의_익절가는_현재가보다_낮고_손절가는_현재가와_청산가_사이여야_한다() {
        btc.increase("SHORT", MARGIN, ENTRY_PRICE, 10); // 청산가 1억 960만

        btc.changeTakeProfitAndStopLoss(new BigDecimal("90000000"), new BigDecimal("105000000"), ENTRY_PRICE);

        assertInvalidTpSl(() -> btc.changeTakeProfitAndStopLoss(new BigDecimal("101000000"), null, ENTRY_PRICE));
        assertInvalidTpSl(() -> btc.changeTakeProfitAndStopLoss(null, new BigDecimal("99000000"), ENTRY_PRICE));
        assertInvalidTpSl(() -> btc.changeTakeProfitAndStopLoss(null, new BigDecimal("109600000"), ENTRY_PRICE));
    }

    @Test
    void 익절가와_손절가는_비워서_해제할_수_있다() {
        btc.increase("LONG", MARGIN, ENTRY_PRICE, 10);
        btc.changeTakeProfitAndStopLoss(new BigDecimal("110000000"), new BigDecimal("95000000"), ENTRY_PRICE);

        btc.changeTakeProfitAndStopLoss(null, null, ENTRY_PRICE);

        assertThat(btc.getTakeProfitPrice()).isNull();
        assertThat(btc.getStopLossPrice()).isNull();
    }

    @Test
    void 포지션이_없으면_익절가와_손절가를_설정할_수_없다() {
        assertThatThrownBy(() -> btc.changeTakeProfitAndStopLoss(new BigDecimal("110000000"), null, ENTRY_PRICE))
                .isInstanceOf(MockBitException.class)
                .extracting("errorCode").isEqualTo(MockbitErrorCode.NO_POSITION);
    }

    @Test
    void 롱은_익절가_이상에서_익절되고_손절가_이하에서_손절된다() {
        btc.increase("LONG", MARGIN, ENTRY_PRICE, 10);
        btc.changeTakeProfitAndStopLoss(new BigDecimal("110000000"), new BigDecimal("95000000"), ENTRY_PRICE);

        assertThat(btc.isTakeProfitTriggered(new BigDecimal("109999999"))).isFalse();
        assertThat(btc.isTakeProfitTriggered(new BigDecimal("110000000"))).isTrue();
        assertThat(btc.isStopLossTriggered(new BigDecimal("95000001"))).isFalse();
        assertThat(btc.isStopLossTriggered(new BigDecimal("95000000"))).isTrue();
    }

    @Test
    void 숏은_익절가_이하에서_익절되고_손절가_이상에서_손절된다() {
        btc.increase("SHORT", MARGIN, ENTRY_PRICE, 10);
        btc.changeTakeProfitAndStopLoss(new BigDecimal("90000000"), new BigDecimal("105000000"), ENTRY_PRICE);

        assertThat(btc.isTakeProfitTriggered(new BigDecimal("90000001"))).isFalse();
        assertThat(btc.isTakeProfitTriggered(new BigDecimal("90000000"))).isTrue();
        assertThat(btc.isStopLossTriggered(new BigDecimal("104999999"))).isFalse();
        assertThat(btc.isStopLossTriggered(new BigDecimal("105000000"))).isTrue();
    }

    @Test
    void 설정하지_않은_익절_손절은_발동하지_않는다() {
        btc.increase("LONG", MARGIN, ENTRY_PRICE, 10);

        assertThat(btc.isTakeProfitTriggered(new BigDecimal("999999999"))).isFalse();
        assertThat(btc.isStopLossTriggered(new BigDecimal("1"))).isFalse();
    }

    @Test
    void 포지션을_모두_닫으면_익절가와_손절가도_지워지고_일부만_닫으면_남는다() {
        btc.increase("LONG", MARGIN, ENTRY_PRICE, 10);
        btc.changeTakeProfitAndStopLoss(new BigDecimal("110000000"), new BigDecimal("95000000"), ENTRY_PRICE);

        btc.reduce(new BigDecimal("0.04"), ENTRY_PRICE);
        assertThat(btc.getTakeProfitPrice()).isEqualByComparingTo("110000000");

        btc.reduce(new BigDecimal("0.06"), ENTRY_PRICE);
        assertThat(btc.getTakeProfitPrice()).isNull();
        assertThat(btc.getStopLossPrice()).isNull();
    }

    private void assertInvalidTpSl(org.assertj.core.api.ThrowableAssert.ThrowingCallable call) {
        assertThatThrownBy(call)
                .isInstanceOf(MockBitException.class)
                .extracting("errorCode").isEqualTo(MockbitErrorCode.INVALID_TP_SL);
    }

    @Test
    void 포지션이_없으면_청산_대상이_아니다() {
        assertThat(btc.isLiquidationTriggered(new BigDecimal("1"))).isFalse();
    }
}
