package com.example.mockbit.order;

import com.example.mockbit.account.application.AccountService;
import com.example.mockbit.account.application.TradingLock;
import com.example.mockbit.account.domain.Account;
import com.example.mockbit.account.domain.Position;
import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.common.infrastructure.redis.PriceStore;
import com.example.mockbit.market.domain.Market;
import com.example.mockbit.order.application.OrderService;
import com.example.mockbit.order.application.PendingLimitOrderBook;
import com.example.mockbit.order.application.PendingSellOrders;
import com.example.mockbit.order.application.request.BuyLimitOrderAppRequest;
import com.example.mockbit.order.application.request.CancelLimitOrderAppRequest;
import com.example.mockbit.order.application.request.SellLimitOrderAppRequest;
import com.example.mockbit.order.application.response.BuyLimitOrderAppResponse;
import com.example.mockbit.order.application.response.SellLimitOrderAppResponse;
import com.example.mockbit.order.domain.Order;
import com.example.mockbit.order.infrastructure.LimitOrderEventPublisher;
import com.example.mockbit.order.support.InMemoryLimitOrderRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderServiceTest {

    private static final Long USER_ID = 1L;
    private static final Long OTHER_USER_ID = 2L;

    @Mock
    private LimitOrderEventPublisher limitOrderEventPublisher;

    @Mock
    private AccountService accountService;

    @Mock
    private TradingLock tradingLock;

    @Mock
    private PriceStore priceStore;

    private InMemoryLimitOrderRepository limitOrderRepository;
    private PendingLimitOrderBook orderBook;
    private Position btc;
    private OrderService orderService;

    @BeforeEach
    void setUp() {
        limitOrderRepository = new InMemoryLimitOrderRepository();
        orderBook = new PendingLimitOrderBook();
        btc = new Position(null, Market.BTC);
        orderService = new OrderService(
                limitOrderRepository, limitOrderEventPublisher, orderBook,
                new PendingSellOrders(limitOrderRepository, orderBook, limitOrderEventPublisher),
                accountService, tradingLock, priceStore);
        lenient().when(priceStore.getCurrentPrice(Market.BTC)).thenReturn(new BigDecimal("100000000"));
        lenient().when(tradingLock.acquire(any(), any(Market.class)))
                .thenAnswer(invocation -> new TradingLock.LockedAccount(new Account(null), btc));
    }

    private BuyLimitOrderAppRequest buyRequest() {
        return new BuyLimitOrderAppRequest(null, "95000000", "1000000", 10, "LONG", "BUY");
    }

    private void holdLong() {
        btc.increase("LONG", new BigDecimal("1000000"), new BigDecimal("100000000"), 10); // 0.1 BTC
    }

    @Test
    void 지정가_매수는_증거금을_먼저_차감하고_미체결로_등록한다() {
        BuyLimitOrderAppResponse response = orderService.executeBuyLimitOrder(USER_ID, buyRequest());

        verify(accountService).reserveMargin(USER_ID, new BigDecimal("1000000"));
        Order saved = limitOrderRepository.findById(response.id()).orElseThrow();
        assertThat(saved.getPrice()).isEqualTo("95000000");
        assertThat(saved.getMarketPrice()).isEqualTo("100000000");
        assertThat(saved.getOrderPrice()).isEqualTo("1000000");
        assertThat(saved.getLeverage()).isEqualTo(10);
        verify(limitOrderEventPublisher).publishCreated(saved);
        verify(tradingLock, atLeastOnce()).lockAccount(USER_ID);
        assertThat(orderBook.size()).isEqualTo(1); // 다음 시세부터 곧바로 체결 대상이 된다
    }

    @Test
    void 레버리지는_100배까지만_받는다() {
        orderService.executeBuyLimitOrder(USER_ID,
                new BuyLimitOrderAppRequest(null, "95000000", "1000000", 100, "LONG", "BUY"));

        assertThatThrownBy(() -> orderService.executeBuyLimitOrder(USER_ID,
                new BuyLimitOrderAppRequest(null, "95000000", "1000000", 101, "LONG", "BUY")))
                .extracting("errorCode").isEqualTo(MockbitErrorCode.INVALID_ORDER_VALUE);
    }

    @Test
    void 잔고가_부족하면_지정가_매수가_등록되지_않는다() {
        doThrow(new MockBitException(MockbitErrorCode.NOT_ENOUGH_BALANCE))
                .when(accountService).reserveMargin(any(), any());

        assertThatThrownBy(() -> orderService.executeBuyLimitOrder(USER_ID, buyRequest()))
                .isInstanceOf(MockBitException.class)
                .extracting("errorCode").isEqualTo(MockbitErrorCode.NOT_ENOUGH_BALANCE);

        assertThat(limitOrderRepository.findAll()).isEmpty();
        verify(limitOrderEventPublisher, never()).publishCreated(any());
    }

    @Test
    void 반대_포지션을_들고_있으면_지정가_매수가_등록되지_않는다() {
        doThrow(new MockBitException(MockbitErrorCode.ALREADY_IN_POSITION))
                .when(accountService).validatePositionOpenable(USER_ID, Market.BTC, "LONG");

        assertThatThrownBy(() -> orderService.executeBuyLimitOrder(USER_ID, buyRequest()))
                .isInstanceOf(MockBitException.class)
                .extracting("errorCode").isEqualTo(MockbitErrorCode.ALREADY_IN_POSITION);

        verify(accountService, never()).reserveMargin(any(), any());
        assertThat(limitOrderRepository.findAll()).isEmpty();
    }

    @Test
    void 롱_숏이_아닌_포지션이나_1_미만_레버리지는_거부한다() {
        assertThatThrownBy(() -> orderService.executeBuyLimitOrder(USER_ID,
                new BuyLimitOrderAppRequest(null, "95000000", "1000000", 10, "UP", "BUY")))
                .extracting("errorCode").isEqualTo(MockbitErrorCode.INVALID_ORDER_TYPE);
        assertThatThrownBy(() -> orderService.executeBuyLimitOrder(USER_ID,
                new BuyLimitOrderAppRequest(null, "95000000", "1000000", 0, "LONG", "BUY")))
                .extracting("errorCode").isEqualTo(MockbitErrorCode.INVALID_ORDER_VALUE);
        assertThatThrownBy(() -> orderService.executeBuyLimitOrder(USER_ID,
                new BuyLimitOrderAppRequest(null, "0", "1000000", 10, "LONG", "BUY")))
                .extracting("errorCode").isEqualTo(MockbitErrorCode.INVALID_ORDER_VALUE);
    }

    @Test
    void 지정가_매도는_원화를_건드리지_않고_수량과_함께_등록한다() {
        holdLong();

        SellLimitOrderAppResponse response = orderService.executeSellLimitOrder(USER_ID,
                new SellLimitOrderAppRequest(null, "110000000", "0.1", "LONG", "SELL"));

        Order saved = limitOrderRepository.findById(response.id()).orElseThrow();
        assertThat(saved.getQuantity()).isEqualTo("0.1");
        assertThat(saved.getOrderPrice()).isEqualTo("11000000"); // 0.1 BTC × 주문가 1.1억
        assertThat(saved.getPosition()).isEqualTo("LONG");
        assertThat(saved.isSell()).isTrue();
        verify(accountService, never()).reserveMargin(any(), any());
        verify(limitOrderEventPublisher).publishCreated(saved);
    }

    @Test
    void 보유_수량보다_많은_지정가_매도는_거부한다() {
        holdLong();

        assertThatThrownBy(() -> orderService.executeSellLimitOrder(USER_ID,
                new SellLimitOrderAppRequest(null, "110000000", "0.5", "LONG", "SELL")))
                .isInstanceOf(MockBitException.class)
                .extracting("errorCode").isEqualTo(MockbitErrorCode.NOT_ENOUGH_QUANTITY);

        assertThat(limitOrderRepository.findAll()).isEmpty();
    }

    @Test
    void 이미_지정가_매도에_묶인_수량은_다시_매도_주문할_수_없다() {
        holdLong(); // 0.1 BTC
        orderService.executeSellLimitOrder(USER_ID,
                new SellLimitOrderAppRequest(null, "110000000", "0.07", "LONG", "SELL"));

        assertThatThrownBy(() -> orderService.executeSellLimitOrder(USER_ID,
                new SellLimitOrderAppRequest(null, "120000000", "0.04", "LONG", "SELL")))
                .isInstanceOf(MockBitException.class)
                .extracting("errorCode").isEqualTo(MockbitErrorCode.QUANTITY_LOCKED_IN_ORDERS);

        // 남은 0.03 BTC까지는 주문할 수 있다
        orderService.executeSellLimitOrder(USER_ID,
                new SellLimitOrderAppRequest(null, "120000000", "0.03", "LONG", "SELL"));
        assertThat(limitOrderRepository.findAll()).hasSize(2);
    }

    @Test
    void 지정가_매도를_취소하면_묶였던_수량을_다시_주문할_수_있다() {
        holdLong();
        SellLimitOrderAppResponse first = orderService.executeSellLimitOrder(USER_ID,
                new SellLimitOrderAppRequest(null, "110000000", "0.1", "LONG", "SELL"));

        orderService.deleteOrderByOrderId(USER_ID, new CancelLimitOrderAppRequest(first.id()));

        orderService.executeSellLimitOrder(USER_ID,
                new SellLimitOrderAppRequest(null, "120000000", "0.1", "LONG", "SELL"));
        assertThat(limitOrderRepository.findAll()).hasSize(1);
    }

    @Test
    void 매수_API에_매도_구분을_보내면_거부한다() {
        assertThatThrownBy(() -> orderService.executeBuyLimitOrder(USER_ID,
                new BuyLimitOrderAppRequest(null, "95000000", "1000000", 10, "LONG", "SELL")))
                .extracting("errorCode").isEqualTo(MockbitErrorCode.INVALID_ORDER_TYPE);
    }

    @Test
    void 지정가_매수를_취소하면_증거금을_돌려주고_미체결에서_지운다() {
        BuyLimitOrderAppResponse response = orderService.executeBuyLimitOrder(USER_ID, buyRequest());
        Order order = limitOrderRepository.findById(response.id()).orElseThrow();

        orderService.deleteOrderByOrderId(USER_ID, new CancelLimitOrderAppRequest(response.id()));

        verify(accountService).releaseMargin(USER_ID, new BigDecimal("1000000"));
        verify(limitOrderEventPublisher).publishCancelled(order);
        assertThat(limitOrderRepository.findAll()).isEmpty();
        assertThat(orderBook.size()).isZero();
    }

    @Test
    void 취소하려는_사이에_체결된_주문은_증거금을_돌려주지_않는다() {
        BuyLimitOrderAppResponse response = orderService.executeBuyLimitOrder(USER_ID, buyRequest());
        Order order = limitOrderRepository.findById(response.id()).orElseThrow();
        // 주문을 읽은 뒤 잠금을 기다리는 동안 시세가 닿아 체결된 상황
        when(tradingLock.lockAccount(USER_ID)).thenAnswer(invocation -> {
            limitOrderRepository.delete(order);
            return new Account(null);
        });

        assertThatThrownBy(() -> orderService.deleteOrderByOrderId(USER_ID, new CancelLimitOrderAppRequest(response.id())))
                .isInstanceOf(MockBitException.class)
                .extracting("errorCode").isEqualTo(MockbitErrorCode.NO_ORDER_RESOURCE);

        verify(accountService, never()).releaseMargin(any(), any());
        verify(limitOrderEventPublisher, never()).publishCancelled(any());
    }

    @Test
    void 지정가_매도를_취소해도_원화는_변하지_않는다() {
        holdLong();
        SellLimitOrderAppResponse response = orderService.executeSellLimitOrder(USER_ID,
                new SellLimitOrderAppRequest(null, "110000000", "0.1", "LONG", "SELL"));

        orderService.deleteOrderByOrderId(USER_ID, new CancelLimitOrderAppRequest(response.id()));

        verify(accountService, never()).releaseMargin(any(), any());
        assertThat(limitOrderRepository.findAll()).isEmpty();
    }

    @Test
    void 다른_사용자의_주문은_취소할_수_없다() {
        BuyLimitOrderAppResponse response = orderService.executeBuyLimitOrder(USER_ID, buyRequest());

        assertThatThrownBy(() -> orderService.deleteOrderByOrderId(
                OTHER_USER_ID, new CancelLimitOrderAppRequest(response.id())))
                .isInstanceOf(MockBitException.class)
                .extracting("errorCode").isEqualTo(MockbitErrorCode.USER_ID_NOT_EQUALS_ORDER);

        assertThat(limitOrderRepository.findAll()).hasSize(1);
        verify(accountService, never()).releaseMargin(any(), any());
    }

    @Test
    void 없는_주문은_취소할_수_없다() {
        assertThatThrownBy(() -> orderService.deleteOrderByOrderId(USER_ID, new CancelLimitOrderAppRequest("999")))
                .isInstanceOf(MockBitException.class)
                .extracting("errorCode").isEqualTo(MockbitErrorCode.NO_ORDER_RESOURCE);
    }

    @Test
    void 사용자의_미체결_주문만_조회한다() {
        orderService.executeBuyLimitOrder(USER_ID, buyRequest());
        orderService.executeBuyLimitOrder(USER_ID, buyRequest());
        orderService.executeBuyLimitOrder(OTHER_USER_ID, buyRequest());

        assertThat(orderService.findOrderByUserId(USER_ID).orders()).hasSize(2);
    }
}
