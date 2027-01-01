package com.example.mockbit.order;

import com.example.mockbit.account.domain.Position;
import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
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
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class PendingSellOrdersTest {

    private static final Long USER_ID = 1L;
    private static final Long OTHER_USER_ID = 2L;

    @Mock
    private LimitOrderEventPublisher eventPublisher;

    private InMemoryLimitOrderRepository limitOrderRepository;
    private PendingLimitOrderBook orderBook;
    private PendingSellOrders pendingSellOrders;
    private Position btc;

    @BeforeEach
    void setUp() {
        limitOrderRepository = new InMemoryLimitOrderRepository();
        orderBook = new PendingLimitOrderBook();
        pendingSellOrders = new PendingSellOrders(limitOrderRepository, orderBook, eventPublisher);
        btc = new Position(null, Market.BTC);
        btc.increase("LONG", new BigDecimal("1000000"), new BigDecimal("100000000"), 10); // 0.1 BTC
    }

    private Order pending(Long userId, String sellOrBuy, String quantity) {
        Order order = Order.builder()
                .userId(userId).price("110000000").marketPrice("100000000").orderPrice("1000000")
                .leverage(10).position("LONG").sellOrBuy(sellOrBuy).quantity(quantity).build();
        limitOrderRepository.save(order);
        orderBook.add(order);
        return order;
    }

    @Test
    void 묶인_수량은_내_지정가_매도_주문의_수량_합이다() {
        pending(USER_ID, "SELL", "0.04");
        pending(USER_ID, "SELL", "0.03");
        pending(USER_ID, "BUY", null);
        pending(OTHER_USER_ID, "SELL", "0.5");

        assertThat(pendingSellOrders.reservedAmount(USER_ID, Market.BTC)).isEqualByComparingTo("0.07");
        assertThat(pendingSellOrders.sellableAmount(USER_ID, btc)).isEqualByComparingTo("0.03");
    }

    @Test
    void 판매_가능_수량까지는_팔_수_있다() {
        pending(USER_ID, "SELL", "0.07");

        pendingSellOrders.validateSellable(USER_ID, btc, new BigDecimal("0.03"));
    }

    @Test
    void 판매_가능_수량을_넘으면_주문에_묶여_있다고_알린다() {
        pending(USER_ID, "SELL", "0.07");

        assertThatThrownBy(() -> pendingSellOrders.validateSellable(USER_ID, btc, new BigDecimal("0.03000001")))
                .isInstanceOf(MockBitException.class)
                .extracting("errorCode").isEqualTo(MockbitErrorCode.QUANTITY_LOCKED_IN_ORDERS);
    }

    @Test
    void 보유_수량_자체를_넘으면_수량_부족이다() {
        assertThatThrownBy(() -> pendingSellOrders.validateSellable(USER_ID, btc, new BigDecimal("0.2")))
                .isInstanceOf(MockBitException.class)
                .extracting("errorCode").isEqualTo(MockbitErrorCode.NOT_ENOUGH_QUANTITY);
    }

    @Test
    void 포지션이_닫히면_내_매도_주문만_지우고_매수_주문과_남의_주문은_둔다() {
        Order sell1 = pending(USER_ID, "SELL", "0.04");
        Order sell2 = pending(USER_ID, "SELL", "0.03");
        Order buy = pending(USER_ID, "BUY", null);
        Order others = pending(OTHER_USER_ID, "SELL", "0.5");

        List<Order> cancelled = pendingSellOrders.cancelAll(USER_ID, Market.BTC);

        assertThat(cancelled).containsExactly(sell1, sell2);
        assertThat(limitOrderRepository.findAll()).containsExactly(buy, others);
        assertThat(orderBook.size()).isEqualTo(2);
        verify(eventPublisher, times(2)).publishCancelled(any());
        verify(eventPublisher).publishCancelled(sell1);
    }
}
