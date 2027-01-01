package com.example.mockbit.account;

import com.example.mockbit.account.application.PositionTriggerService;
import com.example.mockbit.account.application.TradingLock;
import com.example.mockbit.account.domain.Account;
import com.example.mockbit.account.domain.Position;
import com.example.mockbit.account.domain.RealizedProfit;
import com.example.mockbit.account.domain.repository.RealizedProfitRepository;
import com.example.mockbit.market.domain.Market;
import com.example.mockbit.order.application.PendingSellOrders;
import com.example.mockbit.order.application.TradeNotifier;
import com.example.mockbit.order.domain.OrderResult;
import com.example.mockbit.order.domain.repository.OrderResultRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PositionTriggerServiceTest {

    private static final Long USER_ID = 1L;
    private static final BigDecimal ENTRY_PRICE = new BigDecimal("100000000");

    @InjectMocks
    private PositionTriggerService positionTriggerService;

    @Mock
    private TradingLock tradingLock;

    @Mock
    private OrderResultRepository orderResultRepository;

    @Mock
    private RealizedProfitRepository realizedProfitRepository;

    @Mock
    private PendingSellOrders pendingSellOrders;

    @Mock
    private TradeNotifier tradeNotifier;

    private Account account;
    private Position btc;

    @BeforeEach
    void setUp() {
        account = new Account(null); // 초기 잔고 1,000만 원
        btc = new Position(null, Market.BTC);
        lenient().when(tradingLock.acquire(USER_ID, Market.BTC)).thenReturn(new TradingLock.LockedAccount(account, btc));
    }

    /** 증거금 100만 원, 10배 롱 0.1 BTC. 청산가 9,040만. */
    private void openLong() {
        account.deductBalance(new BigDecimal("1000000"));
        btc.increase("LONG", new BigDecimal("1000000"), ENTRY_PRICE, 10);
    }

    private OrderResult savedResult() {
        ArgumentCaptor<OrderResult> saved = ArgumentCaptor.forClass(OrderResult.class);
        verify(orderResultRepository).save(saved.capture());
        return saved.getValue();
    }

    private RealizedProfit savedProfit() {
        ArgumentCaptor<RealizedProfit> saved = ArgumentCaptor.forClass(RealizedProfit.class);
        verify(realizedProfitRepository).save(saved.capture());
        return saved.getValue();
    }

    @Test
    void 청산가에_닿으면_포지션을_닫고_손실을_뺀_나머지_증거금을_돌려준다() {
        openLong();

        boolean closed = positionTriggerService.closeIfTriggered(USER_ID, Market.BTC, new BigDecimal("90400000"));

        assertThat(closed).isTrue();
        assertThat(btc.hasPosition()).isFalse();
        assertThat(account.getBalance()).isEqualByComparingTo("9040000"); // 유지 증거금 4만 원이 남는다

        OrderResult liquidation = savedResult();
        assertThat(liquidation.getOrderType()).isEqualTo(OrderResult.LIQUIDATION);
        assertThat(liquidation.getPosition()).isEqualTo("LONG");
        assertThat(liquidation.getSellOrBuy()).isEqualTo("SELL");
        assertThat(liquidation.getPrice()).isEqualTo("90400000");
        assertThat(liquidation.getQuantity()).isEqualByComparingTo("0.1");
        assertThat(liquidation.getMargin()).isEqualByComparingTo("1000000");
        assertThat(liquidation.getRealizedProfit()).isEqualByComparingTo("-960000");

        RealizedProfit profit = savedProfit();
        assertThat(profit.getUserId()).isEqualTo(USER_ID);
        assertThat(profit.getProfitAmount()).isEqualByComparingTo("-960000");
        assertThat(profit.getPosition()).isEqualTo("LONG");
        assertThat(profit.getReason()).isEqualTo(RealizedProfit.LIQUIDATION);
    }

    @Test
    void 시세가_청산가를_건너뛰어도_잃는_돈은_증거금까지다() {
        openLong();

        positionTriggerService.closeIfTriggered(USER_ID, Market.BTC, new BigDecimal("80000000"));

        assertThat(account.getBalance()).isEqualByComparingTo("9000000");
        assertThat(savedProfit().getProfitAmount()).isEqualByComparingTo("-1000000");
    }

    @Test
    void 익절가에_닿으면_그_시세에_전량을_닫고_이익을_돌려준다() {
        openLong();
        btc.changeTakeProfitAndStopLoss(new BigDecimal("110000000"), new BigDecimal("95000000"), ENTRY_PRICE);

        boolean closed = positionTriggerService.closeIfTriggered(USER_ID, Market.BTC, new BigDecimal("111000000"));

        assertThat(closed).isTrue();
        assertThat(btc.hasPosition()).isFalse();
        assertThat(btc.getTakeProfitPrice()).isNull();
        assertThat(account.getBalance()).isEqualByComparingTo("11100000"); // 증거금 100만 + 이익 110만

        OrderResult result = savedResult();
        assertThat(result.getOrderType()).isEqualTo(OrderResult.TAKE_PROFIT);
        assertThat(result.getPrice()).isEqualTo("111000000");
        assertThat(result.getRealizedProfit()).isEqualByComparingTo("1100000");
        assertThat(savedProfit().getReason()).isEqualTo(RealizedProfit.SELL);
        verify(tradeNotifier).notifyAfterCommit(eq(USER_ID), eq(TradeNotifier.TAKE_PROFIT), anyString(), eq(result));
    }

    @Test
    void 손절가에_닿으면_그_시세에_전량을_닫고_남은_증거금을_돌려준다() {
        openLong();
        btc.changeTakeProfitAndStopLoss(null, new BigDecimal("95000000"), ENTRY_PRICE);

        positionTriggerService.closeIfTriggered(USER_ID, Market.BTC, new BigDecimal("94000000"));

        assertThat(account.getBalance()).isEqualByComparingTo("9400000"); // 증거금 100만 - 손실 60만
        OrderResult result = savedResult();
        assertThat(result.getOrderType()).isEqualTo(OrderResult.STOP_LOSS);
        assertThat(result.getRealizedProfit()).isEqualByComparingTo("-600000");
        verify(tradeNotifier).notifyAfterCommit(eq(USER_ID), eq(TradeNotifier.STOP_LOSS), anyString(), eq(result));
    }

    @Test
    void 손절가와_청산가를_한_번에_지나면_강제_청산으로_처리한다() {
        openLong();
        btc.changeTakeProfitAndStopLoss(null, new BigDecimal("95000000"), ENTRY_PRICE);

        positionTriggerService.closeIfTriggered(USER_ID, Market.BTC, new BigDecimal("90000000"));

        assertThat(savedResult().getOrderType()).isEqualTo(OrderResult.LIQUIDATION);
        verify(tradeNotifier).notifyAfterCommit(eq(USER_ID), eq(TradeNotifier.LIQUIDATION), anyString(), any());
    }

    @Test
    void 포지션이_닫히면_남아_있던_지정가_매도_주문을_지운다() {
        openLong();

        positionTriggerService.closeIfTriggered(USER_ID, Market.BTC, new BigDecimal("90000000"));

        verify(pendingSellOrders).cancelAll(USER_ID, Market.BTC);
    }

    @Test
    void 잠금을_잡고_보니_조건에_닿지_않으면_아무것도_하지_않는다() {
        openLong();

        boolean closed = positionTriggerService.closeIfTriggered(USER_ID, Market.BTC, new BigDecimal("95000000"));

        assertThat(closed).isFalse();
        assertThat(btc.hasPosition()).isTrue();
        assertThat(account.getBalance()).isEqualByComparingTo("9000000");
        verifyNoInteractions(orderResultRepository, realizedProfitRepository, pendingSellOrders, tradeNotifier);
    }

    @Test
    void 잠금을_잡는_사이_사용자가_먼저_팔았으면_아무것도_하지_않는다() {
        // 시세 스레드가 본 포지션은 있었지만, 잠금을 잡고 다시 읽으니 이미 닫혀 있는 상황
        when(tradingLock.acquire(USER_ID, Market.BTC)).thenReturn(new TradingLock.LockedAccount(account, new Position(null, Market.BTC)));

        boolean closed = positionTriggerService.closeIfTriggered(USER_ID, Market.BTC, new BigDecimal("90000000"));

        assertThat(closed).isFalse();
        assertThat(account.getBalance()).isEqualByComparingTo("10000000");
        verifyNoInteractions(orderResultRepository, realizedProfitRepository);
    }
}
