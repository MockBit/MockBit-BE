package com.example.mockbit.account;

import com.example.mockbit.account.application.PositionService;
import com.example.mockbit.account.application.TradingLock;
import com.example.mockbit.account.application.response.PositionAppResponse;
import com.example.mockbit.account.domain.Account;
import com.example.mockbit.account.domain.Position;
import com.example.mockbit.account.domain.repository.PositionRepository;
import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.common.infrastructure.redis.PriceStore;
import com.example.mockbit.market.domain.Market;
import com.example.mockbit.order.application.PendingLimitOrderBook;
import com.example.mockbit.order.application.PendingSellOrders;
import com.example.mockbit.order.domain.Order;
import com.example.mockbit.order.infrastructure.LimitOrderEventPublisher;
import com.example.mockbit.order.support.InMemoryLimitOrderRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class PositionServiceTest {

    private static final Long USER_ID = 1L;

    @Mock
    private PositionRepository positionRepository;

    @Mock
    private TradingLock tradingLock;

    @Mock
    private PriceStore priceStore;

    @Mock
    private LimitOrderEventPublisher limitOrderEventPublisher;

    private InMemoryLimitOrderRepository limitOrderRepository;
    private Position btc;
    private PositionService positionService;

    @BeforeEach
    void setUp() {
        btc = new Position(null, Market.BTC);
        limitOrderRepository = new InMemoryLimitOrderRepository();
        positionService = new PositionService(
                positionRepository, tradingLock,
                new PendingSellOrders(limitOrderRepository, new PendingLimitOrderBook(), limitOrderEventPublisher),
                priceStore);
        lenient().when(positionRepository.findByUserIdAndMarket(USER_ID, Market.BTC)).thenReturn(Optional.of(btc));
        lenient().when(tradingLock.acquire(USER_ID, Market.BTC)).thenReturn(new TradingLock.LockedAccount(new Account(null), btc));
        lenient().when(priceStore.getCurrentPrice(Market.BTC)).thenReturn(new BigDecimal("100000000"));
    }

    private void holdLong() {
        btc.increase("LONG", new BigDecimal("1000000"), new BigDecimal("100000000"), 10); // 0.1 BTC
    }

    private void pendingSell(String quantity) {
        limitOrderRepository.save(Order.builder()
                .userId(USER_ID).price("110000000").marketPrice("100000000").orderPrice("0")
                .leverage(1).position("LONG").sellOrBuy("SELL").quantity(quantity).build());
    }

    @Test
    void 포지션이_없으면_NONE과_빈_값을_돌려준다() {
        PositionAppResponse position = positionService.getPosition(USER_ID, Market.BTC);

        assertThat(position.position()).isEqualTo("NONE");
        assertThat(position.quantity()).isEqualTo("0.00000000");
        assertThat(position.sellableQuantity()).isEqualTo("0.00000000");
        assertThat(position.avgEntryPrice()).isNull();
        assertThat(position.leverage()).isNull();
        assertThat(position.margin()).isEqualTo("0");
        assertThat(position.liquidationPrice()).isNull();
        assertThat(position.takeProfitPrice()).isNull();
        assertThat(position.stopLossPrice()).isNull();
    }

    @Test
    void 포지션을_한눈에_돌려준다() {
        holdLong();

        PositionAppResponse position = positionService.getPosition(USER_ID, Market.BTC);

        assertThat(position.position()).isEqualTo("LONG");
        assertThat(position.quantity()).isEqualTo("0.10000000");
        assertThat(position.sellableQuantity()).isEqualTo("0.10000000");
        assertThat(position.avgEntryPrice()).isEqualTo("100000000");
        assertThat(position.leverage()).isEqualTo("10.00");
        assertThat(position.margin()).isEqualTo("1000000");
        assertThat(position.liquidationPrice()).isEqualTo("90400000");
    }

    @Test
    void 판매_가능_수량은_미체결_지정가_매도_수량을_뺀_값이다() {
        holdLong();
        pendingSell("0.04");
        pendingSell("0.03");
        // 매수 주문은 수량을 묶지 않는다
        limitOrderRepository.save(Order.builder()
                .userId(USER_ID).price("95000000").marketPrice("100000000").orderPrice("1000000")
                .leverage(10).position("LONG").sellOrBuy("BUY").build());

        assertThat(positionService.getPosition(USER_ID, Market.BTC).sellableQuantity()).isEqualTo("0.03000000");
    }

    @Test
    void 익절가와_손절가는_잠금을_잡고_바꾼다() {
        holdLong();

        PositionAppResponse position = positionService.changeTakeProfitAndStopLoss(USER_ID, Market.BTC, "110000000", " 95000000 ");

        verify(tradingLock).acquire(USER_ID, Market.BTC);
        assertThat(position.takeProfitPrice()).isEqualTo("110000000");
        assertThat(position.stopLossPrice()).isEqualTo("95000000");
        assertThat(btc.getTakeProfitPrice()).isEqualByComparingTo("110000000");
    }

    @Test
    void 빈_값은_해제로_본다() {
        holdLong();
        positionService.changeTakeProfitAndStopLoss(USER_ID, Market.BTC, "110000000", "95000000");

        PositionAppResponse position = positionService.changeTakeProfitAndStopLoss(USER_ID, Market.BTC, "", null);

        assertThat(position.takeProfitPrice()).isNull();
        assertThat(position.stopLossPrice()).isNull();
    }

    @Test
    void 숫자가_아닌_가격은_거부한다() {
        holdLong();

        assertThatThrownBy(() -> positionService.changeTakeProfitAndStopLoss(USER_ID, Market.BTC, "abc", null))
                .isInstanceOf(MockBitException.class)
                .extracting("errorCode").isEqualTo(MockbitErrorCode.INVALID_TP_SL);
    }

    @Test
    void 현재가_기준으로_맞지_않는_가격은_이유와_함께_거부한다() {
        holdLong();

        assertThatThrownBy(() -> positionService.changeTakeProfitAndStopLoss(USER_ID, Market.BTC, "99000000", null))
                .isInstanceOf(MockBitException.class)
                .hasMessage("익절가는 현재가보다 높아야 합니다.");
        assertThatThrownBy(() -> positionService.changeTakeProfitAndStopLoss(USER_ID, Market.BTC, null, "90000000"))
                .isInstanceOf(MockBitException.class)
                .hasMessage("손절가는 청산가보다 높아야 합니다.");
    }

    @Test
    void 포지션이_없으면_설정할_수_없다() {
        assertThatThrownBy(() -> positionService.changeTakeProfitAndStopLoss(USER_ID, Market.BTC, "110000000", null))
                .isInstanceOf(MockBitException.class)
                .extracting("errorCode").isEqualTo(MockbitErrorCode.NO_POSITION);
    }
}
