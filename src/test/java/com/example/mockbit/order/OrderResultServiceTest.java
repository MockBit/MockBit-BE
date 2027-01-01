package com.example.mockbit.order;

import com.example.mockbit.account.application.AccountService;
import com.example.mockbit.account.application.PositionTickService;
import com.example.mockbit.account.application.TradingLock;
import com.example.mockbit.account.domain.Account;
import com.example.mockbit.account.domain.ClosedPosition;
import com.example.mockbit.account.domain.Position;
import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.common.infrastructure.redis.PriceStore;
import com.example.mockbit.common.infrastructure.redis.RedisService;
import com.example.mockbit.market.domain.Market;
import com.example.mockbit.order.application.OrderResultService;
import com.example.mockbit.order.application.PendingLimitOrderBook;
import com.example.mockbit.order.application.PendingSellOrders;
import com.example.mockbit.order.application.TradeNotifier;
import com.example.mockbit.order.application.request.BuyMarketOrderAppRequest;
import com.example.mockbit.order.application.request.SellMarketOrderAppRequest;
import com.example.mockbit.order.application.response.BuyMarketOrderAppResponse;
import com.example.mockbit.order.application.response.SellMarketOrderAppResponse;
import com.example.mockbit.order.domain.Order;
import com.example.mockbit.order.domain.OrderResult;
import com.example.mockbit.order.domain.repository.OrderResultRepository;
import com.example.mockbit.order.infrastructure.LimitOrderEventPublisher;
import com.example.mockbit.order.support.InMemoryLimitOrderRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class OrderResultServiceTest {

    private static final Long USER_ID = 1L;
    private static final String CURRENT_PRICE_KEY = "current-price:BTC";
    private static final String CURRENT_PRICE_TIME_KEY = "current-price-time:BTC";

    @Mock
    private OrderResultRepository orderResultRepository;

    @Mock
    private AccountService accountService;

    @Mock
    private PositionTickService positionTickService;

    @Mock
    private RedisService redisService;

    @Mock
    private TradingLock tradingLock;

    @Mock
    private TradeNotifier tradeNotifier;

    @Mock
    private LimitOrderEventPublisher limitOrderEventPublisher;

    private InMemoryLimitOrderRepository limitOrderRepository;
    private Position btc;
    private OrderResultService orderResultService;

    @BeforeEach
    void setUp() {
        // 현재가는 실제 운영과 같이 Redis에 문자열로 들어 있다.
        lenient().when(redisService.getData(CURRENT_PRICE_KEY)).thenReturn("100000000");
        // 방금 받은 시세다. 오래된 시세로는 주문을 받지 않는다.
        lenient().when(redisService.getData(CURRENT_PRICE_TIME_KEY))
                .thenAnswer(invocation -> String.valueOf(System.currentTimeMillis()));
        lenient().when(accountService.buyAtMarket(any(), any(Market.class), any(), any(), anyInt(), any()))
                .thenReturn(new BigDecimal("0.10000000"));
        lenient().when(accountService.openReservedPosition(any(), any(Market.class), any(), any(), anyInt(), any()))
                .thenReturn(new BigDecimal("0.10526316"));
        // 증거금 100만이 묶인 0.1 BTC를 닫아 110만을 돌려받은 경우
        lenient().when(accountService.closePosition(any(), any(Market.class), any(), any(), any()))
                .thenReturn(new ClosedPosition(Market.BTC, 
                        "LONG", new BigDecimal("0.1"), new BigDecimal("1000000"), new BigDecimal("1100000")));
        limitOrderRepository = new InMemoryLimitOrderRepository();
        btc = new Position(null, Market.BTC);
        lenient().when(tradingLock.acquire(USER_ID, Market.BTC))
                .thenAnswer(invocation -> new TradingLock.LockedAccount(new Account(null), btc));
        orderResultService = new OrderResultService(
                orderResultRepository, limitOrderRepository,
                new PendingSellOrders(limitOrderRepository, new PendingLimitOrderBook(), limitOrderEventPublisher),
                accountService, positionTickService, tradingLock, tradeNotifier,
                new PriceStore(redisService, java.time.Clock.systemUTC()));
    }

    private void holdLong() {
        btc.increase("LONG", new BigDecimal("1000000"), new BigDecimal("100000000"), 10); // 0.1 BTC
    }

    private Order pendingBuy() {
        Order order = Order.builder()
                .userId(USER_ID).price("95000000").marketPrice("100000000")
                .orderPrice("1000000").leverage(10).position("LONG").sellOrBuy("BUY")
                .build();
        limitOrderRepository.save(order);
        return order;
    }

    private Order pendingSell(String quantity) {
        Order order = Order.builder()
                .userId(USER_ID).price("110000000").marketPrice("100000000")
                .orderPrice("11000000").leverage(1).position("LONG").sellOrBuy("SELL").quantity(quantity)
                .build();
        limitOrderRepository.save(order);
        return order;
    }

    private OrderResult savedResult() {
        ArgumentCaptor<OrderResult> saved = ArgumentCaptor.forClass(OrderResult.class);
        verify(orderResultRepository).save(saved.capture());
        return saved.getValue();
    }

    @Test
    void 시장가_매수는_현재가로_체결하고_체결_내역을_남긴다() {
        BuyMarketOrderAppResponse response = orderResultService.executeBuyMarketOrder(
                USER_ID, new BuyMarketOrderAppRequest(null, "1000000", 10, "LONG", "BUY"));

        verify(accountService).buyAtMarket(
                USER_ID, Market.BTC, new BigDecimal("1000000"), new BigDecimal("100000000"), 10, "LONG");
        OrderResult saved = savedResult();
        assertThat(saved.getOrderType()).isEqualTo(OrderResult.MARKET);
        assertThat(saved.getQuantity()).isEqualByComparingTo("0.1");
        assertThat(saved.getMargin()).isEqualByComparingTo("1000000");
        assertThat(saved.getRealizedProfit()).isNull();
        assertThat(response.price()).isEqualTo("100000000");
        assertThat(response.orderPrice()).isEqualTo("1000000");
        assertThat(response.sellOrBuy()).isEqualTo("BUY");
    }

    @Test
    void 시장가_매도는_현재가로_체결하고_체결_금액을_남긴다() {
        holdLong();

        SellMarketOrderAppResponse response = orderResultService.executeSellMarketOrder(
                USER_ID, new SellMarketOrderAppRequest(null, "0.1", "LONG", "SELL"));

        verify(accountService).closePosition(USER_ID, Market.BTC, new BigDecimal("0.1"), new BigDecimal("100000000"), null);
        OrderResult saved = savedResult();
        assertThat(saved.getOrderType()).isEqualTo(OrderResult.MARKET);
        assertThat(saved.getQuantity()).isEqualByComparingTo("0.1");
        assertThat(saved.getMargin()).isEqualByComparingTo("1000000");
        assertThat(saved.getRealizedProfit()).isEqualByComparingTo("100000");
        assertThat(response.price()).isEqualTo("100000000");
        assertThat(response.orderPrice()).isEqualTo("10000000"); // 0.1 BTC × 1억
        assertThat(response.position()).isEqualTo("LONG");
    }

    @Test
    void 현재가가_지수_표기_문자열이어도_체결한다() {
        lenient().when(redisService.getData(CURRENT_PRICE_KEY)).thenReturn("1.0E8");

        BuyMarketOrderAppResponse response = orderResultService.executeBuyMarketOrder(
                USER_ID, new BuyMarketOrderAppRequest(null, "1000000", 10, "LONG", "BUY"));

        assertThat(response.price()).isEqualTo("100000000");
    }

    @Test
    void 현재가가_없으면_주문할_수_없다() {
        lenient().when(redisService.getData(CURRENT_PRICE_KEY)).thenReturn(null);

        assertThatThrownBy(() -> orderResultService.executeBuyMarketOrder(
                USER_ID, new BuyMarketOrderAppRequest(null, "1000000", 10, "LONG", "BUY")))
                .isInstanceOf(MockBitException.class)
                .extracting("errorCode").isEqualTo(MockbitErrorCode.NOT_EXISTS_CURRENT_PRICE);

        verify(accountService, never()).buyAtMarket(any(), any(Market.class), any(), any(), anyInt(), any());
    }

    @Test
    void 잔고_부족은_원래_에러_코드_그대로_전달한다() {
        doThrow(new MockBitException(MockbitErrorCode.NOT_ENOUGH_BALANCE))
                .when(accountService).buyAtMarket(any(), any(Market.class), any(), any(), anyInt(), any());

        assertThatThrownBy(() -> orderResultService.executeBuyMarketOrder(
                USER_ID, new BuyMarketOrderAppRequest(null, "1000000", 10, "LONG", "BUY")))
                .isInstanceOf(MockBitException.class)
                .extracting("errorCode").isEqualTo(MockbitErrorCode.NOT_ENOUGH_BALANCE);

        verify(orderResultRepository, never()).save(any());
    }

    @Test
    void 보유_수량보다_많은_시장가_매도는_거부한다() {
        holdLong();

        assertThatThrownBy(() -> orderResultService.executeSellMarketOrder(
                USER_ID, new SellMarketOrderAppRequest(null, "0.5", "LONG", "SELL")))
                .isInstanceOf(MockBitException.class)
                .extracting("errorCode").isEqualTo(MockbitErrorCode.NOT_ENOUGH_QUANTITY);
    }

    @Test
    void 지정가_매도에_묶인_수량은_시장가로_팔_수_없다() {
        holdLong(); // 0.1 BTC
        pendingSell("0.07");

        assertThatThrownBy(() -> orderResultService.executeSellMarketOrder(
                USER_ID, new SellMarketOrderAppRequest(null, "0.05", "LONG", "SELL")))
                .isInstanceOf(MockBitException.class)
                .extracting("errorCode").isEqualTo(MockbitErrorCode.QUANTITY_LOCKED_IN_ORDERS);
        verify(accountService, never()).closePosition(any(), any(Market.class), any(), any(), any());

        orderResultService.executeSellMarketOrder(USER_ID, new SellMarketOrderAppRequest(null, "0.03", "LONG", "SELL"));
        verify(accountService).closePosition(USER_ID, Market.BTC, new BigDecimal("0.03"), new BigDecimal("100000000"), null);
    }

    @Test
    void 시장가_주문은_사용자_잠금을_잡고_처리한다() {
        orderResultService.executeBuyMarketOrder(USER_ID, new BuyMarketOrderAppRequest(null, "1000000", 10, "LONG", "BUY"));

        verify(tradingLock).lockAccount(USER_ID);
    }

    @Test
    void 영_이하이거나_숫자가_아닌_수량은_거부한다() {
        assertThatThrownBy(() -> orderResultService.executeSellMarketOrder(
                USER_ID, new SellMarketOrderAppRequest(null, "-0.1", "LONG", "SELL")))
                .extracting("errorCode").isEqualTo(MockbitErrorCode.INVALID_ORDER_VALUE);
        assertThatThrownBy(() -> orderResultService.executeSellMarketOrder(
                USER_ID, new SellMarketOrderAppRequest(null, "abc", "LONG", "SELL")))
                .extracting("errorCode").isEqualTo(MockbitErrorCode.INVALID_ORDER_VALUE);
    }

    @Test
    void 매수_매도_구분이_비어_있으면_API의_구분을_쓴다() {
        BuyMarketOrderAppResponse response = orderResultService.executeBuyMarketOrder(
                USER_ID, new BuyMarketOrderAppRequest(null, "1000000", 10, "LONG", null));

        assertThat(response.sellOrBuy()).isEqualTo("BUY");
    }

    @Test
    void 지정가_매수_체결은_증거금을_다시_차감하지_않고_주문가로_진입한다() {
        Order order = pendingBuy();

        boolean filled = orderResultService.fillLimitOrder(order);

        assertThat(filled).isTrue();
        assertThat(limitOrderRepository.findAll()).isEmpty();
        verify(accountService).openReservedPosition(
                USER_ID, Market.BTC, new BigDecimal("1000000"), new BigDecimal("95000000"), 10, "LONG");
        verify(accountService, never()).reserveMargin(any(), any());
        verify(accountService, never()).buyAtMarket(any(), any(Market.class), any(), any(), anyInt(), any());

        OrderResult saved = savedResult();
        assertThat(saved.getPrice()).isEqualTo("95000000");
        assertThat(saved.getOrderType()).isEqualTo(OrderResult.LIMIT);
        assertThat(saved.getQuantity()).isEqualByComparingTo("0.10526316");
        assertThat(saved.getMargin()).isEqualByComparingTo("1000000");
        assertThat(saved.getRealizedProfit()).isNull();
        verify(tradeNotifier).notifyAfterCommit(eq(USER_ID), eq(TradeNotifier.LIMIT_FILLED), anyString(), eq(saved));
    }

    @Test
    void 이미_취소되었거나_체결된_지정가_주문은_다시_체결하지_않는다() {
        Order order = pendingBuy();
        limitOrderRepository.delete(order);

        boolean filled = orderResultService.fillLimitOrder(order);

        assertThat(filled).isFalse();
        verify(accountService, never()).openReservedPosition(any(), any(Market.class), any(), any(), anyInt(), any());
        verify(orderResultRepository, never()).save(any());
        verifyNoInteractions(tradeNotifier);
    }

    @Test
    void 지정가_체결이_거부되면_주문은_미체결_목록에_그대로_남는다() {
        Order order = pendingBuy();
        doThrow(new MockBitException(MockbitErrorCode.ALREADY_IN_POSITION))
                .when(accountService).openReservedPosition(any(), any(Market.class), any(), any(), anyInt(), any());

        assertThatThrownBy(() -> orderResultService.fillLimitOrder(order))
                .isInstanceOf(MockBitException.class);

        assertThat(limitOrderRepository.findById(order.getId())).isPresent();
        verify(orderResultRepository, never()).save(any());
    }

    @Test
    void 체결할_수_없게_된_매수_주문은_지우고_증거금을_돌려준다() {
        Order order = pendingBuy();

        orderResultService.rejectLimitOrder(order, "반대 포지션 보유");

        assertThat(limitOrderRepository.findAll()).isEmpty();
        verify(accountService).releaseMargin(USER_ID, new BigDecimal("1000000"));
        verify(tradeNotifier).notifyAfterCommit(eq(USER_ID), eq(TradeNotifier.LIMIT_REJECTED), anyString(), isNull());
    }

    @Test
    void 체결할_수_없게_된_매도_주문은_지우기만_하고_원화는_건드리지_않는다() {
        Order order = pendingSell("0.1");

        orderResultService.rejectLimitOrder(order, "수량 부족");

        assertThat(limitOrderRepository.findAll()).isEmpty();
        verify(accountService, never()).releaseMargin(any(), any());
    }

    @Test
    void 이미_없는_주문을_다시_정리해도_증거금을_두_번_돌려주지_않는다() {
        Order order = pendingBuy();
        limitOrderRepository.delete(order);

        orderResultService.rejectLimitOrder(order, "중복 처리");

        verify(accountService, never()).releaseMargin(any(), any());
        verifyNoInteractions(tradeNotifier);
    }

    @Test
    void 지정가_매도_체결은_주문한_수량을_주문가로_매도한다() {
        Order order = pendingSell("0.1");

        orderResultService.fillLimitOrder(order);

        verify(accountService).closePosition(USER_ID, Market.BTC, new BigDecimal("0.1"), new BigDecimal("110000000"), "LONG");
        OrderResult saved = savedResult();
        assertThat(saved.getOrderType()).isEqualTo(OrderResult.LIMIT);
        assertThat(saved.getMargin()).isEqualByComparingTo("1000000");
        assertThat(saved.getRealizedProfit()).isEqualByComparingTo("100000");
    }
}
