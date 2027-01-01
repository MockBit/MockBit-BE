package com.example.mockbit.order;

import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.market.domain.Market;
import com.example.mockbit.order.application.LimitOrderMatchingService;
import com.example.mockbit.order.application.OrderResultService;
import com.example.mockbit.order.application.PendingLimitOrderBook;
import com.example.mockbit.order.domain.Order;
import com.example.mockbit.order.infrastructure.LegacyLimitOrderMigration;
import com.example.mockbit.order.support.InMemoryLimitOrderRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LimitOrderMatchingServiceTest {

    private static final Long USER_ID = 1L;

    @Mock
    private OrderResultService orderResultService;

    @Mock
    private LegacyLimitOrderMigration legacyLimitOrderMigration;

    private PendingLimitOrderBook orderBook;
    private InMemoryLimitOrderRepository limitOrderRepository;
    private LimitOrderMatchingService matchingService;

    @BeforeEach
    void setUp() {
        orderBook = new PendingLimitOrderBook();
        limitOrderRepository = new InMemoryLimitOrderRepository();
        matchingService = new LimitOrderMatchingService(
                orderBook, limitOrderRepository, orderResultService, legacyLimitOrderMigration);
        lenient().when(orderResultService.fillLimitOrder(any())).thenReturn(true);
    }

    private Order pendingOrder(String sellOrBuy) {
        Order order = Order.builder()
                .price("95000000").marketPrice("100000000").orderPrice("1000000")
                .userId(USER_ID).leverage(10).position("LONG").sellOrBuy(sellOrBuy)
                .build();
        limitOrderRepository.save(order);
        matchingService.register(order);
        return order;
    }

    @Test
    void 시세가_주문가에_닿으면_체결한다() {
        Order order = pendingOrder("BUY");

        matchingService.matchAndFill(Market.BTC, new BigDecimal("94900000"));

        verify(orderResultService).fillLimitOrder(order);
        assertThat(orderBook.size()).isZero();
    }

    @Test
    void 시세가_닿지_않으면_체결하지_않는다() {
        pendingOrder("BUY");

        matchingService.matchAndFill(Market.BTC, new BigDecimal("97000000"));

        verify(orderResultService, never()).fillLimitOrder(any());
        assertThat(orderBook.size()).isEqualTo(1);
    }

    @Test
    void 같은_주문은_한_번만_체결한다() {
        pendingOrder("BUY");

        matchingService.matchAndFill(Market.BTC, new BigDecimal("95000000"));
        matchingService.matchAndFill(Market.BTC, new BigDecimal("95000000"));

        verify(orderResultService, times(1)).fillLimitOrder(any());
    }

    @Test
    void 이미_취소된_주문이라_체결할_것이_없으면_그대로_넘어간다() {
        Order order = pendingOrder("BUY");
        when(orderResultService.fillLimitOrder(order)).thenReturn(false);

        matchingService.matchAndFill(Market.BTC, new BigDecimal("95000000"));

        verify(orderResultService, never()).rejectLimitOrder(any(), anyString());
        assertThat(orderBook.size()).isZero();
    }

    @Test
    void 반대_포지션처럼_다시_해도_체결될_수_없으면_주문을_취소시킨다() {
        Order order = pendingOrder("BUY");
        doThrow(new MockBitException(MockbitErrorCode.ALREADY_IN_POSITION))
                .when(orderResultService).fillLimitOrder(order);

        matchingService.matchAndFill(Market.BTC, new BigDecimal("95000000"));

        verify(orderResultService).rejectLimitOrder(order, MockbitErrorCode.ALREADY_IN_POSITION.getMessage());
        assertThat(orderBook.size()).isZero();
    }

    @Test
    void 체결_도중_장애가_나면_주문을_버리지_않고_다음_시세에_다시_시도한다() {
        Order order = pendingOrder("BUY");
        when(orderResultService.fillLimitOrder(order))
                .thenThrow(new IllegalStateException("DB 연결 끊김"))
                .thenReturn(true);

        matchingService.matchAndFill(Market.BTC, new BigDecimal("95000000"));

        verify(orderResultService, never()).rejectLimitOrder(any(), anyString());
        assertThat(orderBook.size()).isEqualTo(1);
        assertThat(limitOrderRepository.findById(order.getId())).isPresent();

        matchingService.matchAndFill(Market.BTC, new BigDecimal("95000000"));

        verify(orderResultService, times(2)).fillLimitOrder(order);
        assertThat(orderBook.size()).isZero();
    }

    @Test
    void 취소_처리마저_실패하면_다음_시세에_다시_시도한다() {
        Order order = pendingOrder("BUY");
        doThrow(new MockBitException(MockbitErrorCode.ALREADY_IN_POSITION))
                .when(orderResultService).fillLimitOrder(order);
        doThrow(new IllegalStateException("DB 연결 끊김"))
                .when(orderResultService).rejectLimitOrder(any(), anyString());

        matchingService.matchAndFill(Market.BTC, new BigDecimal("95000000"));

        assertThat(orderBook.size()).isEqualTo(1);
    }

    @Test
    void 한_주문의_실패가_다른_주문의_체결을_막지_않는다() {
        Order failing = pendingOrder("BUY");
        Order succeeding = pendingOrder("BUY");
        doThrow(new MockBitException(MockbitErrorCode.ALREADY_IN_POSITION))
                .when(orderResultService).fillLimitOrder(failing);

        matchingService.matchAndFill(Market.BTC, new BigDecimal("95000000"));

        verify(orderResultService).fillLimitOrder(succeeding);
    }

    @Test
    void 서버가_다시_뜨면_저장소의_미체결_주문을_복구해_체결한다() {
        Order order = pendingOrder("BUY");
        LimitOrderMatchingService restarted = new LimitOrderMatchingService(
                new PendingLimitOrderBook(), limitOrderRepository, orderResultService, legacyLimitOrderMigration);

        restarted.restorePendingOrders();
        restarted.matchAndFill(Market.BTC, new BigDecimal("95000000"));

        verify(orderResultService).fillLimitOrder(order);
    }

    @Test
    void 서버가_뜰_때_예전_Redis_주문을_먼저_옮긴_뒤_복구한다() {
        PendingLimitOrderBook restartedBook = new PendingLimitOrderBook();
        LimitOrderMatchingService restarted = new LimitOrderMatchingService(
                restartedBook, limitOrderRepository, orderResultService, legacyLimitOrderMigration);
        // 옮기는 순간 저장소에 주문이 생긴다
        when(legacyLimitOrderMigration.migrate()).thenAnswer(invocation -> {
            limitOrderRepository.save(Order.builder()
                    .price("95000000").marketPrice("100000000").orderPrice("1000000")
                    .userId(USER_ID).leverage(10).position("LONG").sellOrBuy("BUY").build());
            return 1;
        });

        restarted.restorePendingOrders();

        assertThat(restartedBook.size()).isEqualTo(1);
    }

    @Test
    void 예전_주문을_옮기다_실패해도_DB의_주문은_복구한다() {
        Order order = pendingOrder("BUY");
        PendingLimitOrderBook restartedBook = new PendingLimitOrderBook();
        LimitOrderMatchingService restarted = new LimitOrderMatchingService(
                restartedBook, limitOrderRepository, orderResultService, legacyLimitOrderMigration);
        when(legacyLimitOrderMigration.migrate()).thenThrow(new IllegalStateException("redis down"));

        restarted.restorePendingOrders();
        restarted.matchAndFill(Market.BTC, new BigDecimal("95000000"));

        verify(orderResultService).fillLimitOrder(order);
        inOrder(legacyLimitOrderMigration, orderResultService).verify(legacyLimitOrderMigration).migrate();
    }

    @Test
    void 체결에_실패한_주문이_그_사이_저장소에서_사라졌으면_다시_시도하지_않는다() {
        Order order = pendingOrder("BUY");
        // 회원 탈퇴처럼 주문과 계좌가 함께 지워진 뒤에 체결을 시도한 상황
        when(orderResultService.fillLimitOrder(order)).thenAnswer(invocation -> {
            limitOrderRepository.delete(order);
            throw new IllegalStateException("계좌 없음");
        });

        matchingService.matchAndFill(Market.BTC, new BigDecimal("95000000"));
        matchingService.matchAndFill(Market.BTC, new BigDecimal("95000000"));

        assertThat(orderBook.size()).isZero();
        verify(orderResultService, times(1)).fillLimitOrder(order);
    }
}
