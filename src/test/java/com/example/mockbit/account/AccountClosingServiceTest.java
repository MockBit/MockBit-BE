package com.example.mockbit.account;

import com.example.mockbit.account.application.AccountClosingService;
import com.example.mockbit.account.domain.Account;
import com.example.mockbit.account.domain.repository.AccountRepository;
import com.example.mockbit.account.domain.repository.PositionRepository;
import com.example.mockbit.account.domain.repository.RealizedProfitRepository;
import com.example.mockbit.account.domain.repository.RechargeRepository;
import com.example.mockbit.account.infrastructure.LegacyBtcTableMigration;
import com.example.mockbit.order.application.PendingLimitOrderBook;
import com.example.mockbit.order.domain.Order;
import com.example.mockbit.order.domain.repository.OrderResultRepository;
import com.example.mockbit.order.infrastructure.LimitOrderEventPublisher;
import com.example.mockbit.order.support.InMemoryLimitOrderRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AccountClosingServiceTest {

    private static final Long USER_ID = 1L;
    private static final Long OTHER_USER_ID = 2L;

    @Mock
    private AccountRepository accountRepository;

    @Mock
    private PositionRepository positionRepository;

    @Mock
    private RealizedProfitRepository realizedProfitRepository;

    @Mock
    private RechargeRepository rechargeRepository;

    @Mock
    private OrderResultRepository orderResultRepository;

    @Mock
    private LimitOrderEventPublisher limitOrderEventPublisher;

    @Mock
    private LegacyBtcTableMigration legacyBtcTable;

    private InMemoryLimitOrderRepository limitOrderRepository;
    private PendingLimitOrderBook orderBook;
    private AccountClosingService accountClosingService;

    @BeforeEach
    void setUp() {
        limitOrderRepository = new InMemoryLimitOrderRepository();
        orderBook = new PendingLimitOrderBook();
        accountClosingService = new AccountClosingService(
                accountRepository, positionRepository, realizedProfitRepository, rechargeRepository,
                orderResultRepository, limitOrderRepository, orderBook, limitOrderEventPublisher, legacyBtcTable);
    }

    private Order pendingOrder(Long userId) {
        Order order = Order.builder()
                .symbol("BTC").price("95000000").marketPrice("100000000").orderPrice("1000000")
                .userId(userId).leverage(10).position("LONG").sellOrBuy("BUY")
                .build();
        limitOrderRepository.save(order);
        orderBook.add(order);
        return order;
    }

    @Test
    void 탈퇴하는_사용자의_거래_데이터를_모두_지운다() {
        Account account = new Account(null);
        when(accountRepository.findByUserIdForUpdate(USER_ID)).thenReturn(Optional.of(account));

        accountClosingService.closeAccount(USER_ID);

        verify(orderResultRepository).deleteByUserId(USER_ID);
        verify(realizedProfitRepository).deleteByUserId(USER_ID);
        verify(rechargeRepository).deleteByUserId(USER_ID);
        verify(positionRepository).deleteByUserId(USER_ID);
        verify(legacyBtcTable).deleteByUserId(USER_ID);
        verify(accountRepository).delete(account);
    }

    @Test
    void 계좌를_잠근_뒤에_지우기_시작하고_계좌_삭제는_바로_반영한다() {
        Account account = new Account(null);
        when(accountRepository.findByUserIdForUpdate(USER_ID)).thenReturn(Optional.of(account));

        accountClosingService.closeAccount(USER_ID);

        InOrder order = inOrder(accountRepository, positionRepository);
        order.verify(accountRepository).findByUserIdForUpdate(USER_ID);
        order.verify(positionRepository).deleteByUserId(USER_ID);
        order.verify(accountRepository).delete(account);
        order.verify(accountRepository).flush();
    }

    @Test
    void 미체결_주문은_저장소와_체결_대기_색인에서_함께_사라진다() {
        when(accountRepository.findByUserIdForUpdate(USER_ID)).thenReturn(Optional.of(new Account(null)));
        Order mine = pendingOrder(USER_ID);
        Order others = pendingOrder(OTHER_USER_ID);

        accountClosingService.closeAccount(USER_ID);

        assertThat(limitOrderRepository.findByUserId(USER_ID)).isEmpty();
        assertThat(limitOrderRepository.findByUserId(OTHER_USER_ID)).hasSize(1);
        assertThat(orderBook.size()).isEqualTo(1);
        verify(limitOrderEventPublisher).publishCancelled(mine);
        verify(limitOrderEventPublisher, never()).publishCancelled(others);
    }

    @Test
    void 계좌가_이미_없어도_나머지_데이터는_지운다() {
        when(accountRepository.findByUserIdForUpdate(USER_ID)).thenReturn(Optional.empty());

        accountClosingService.closeAccount(USER_ID);

        verify(positionRepository).deleteByUserId(USER_ID);
        verify(accountRepository, never()).delete(any());
    }
}
