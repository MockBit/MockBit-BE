package com.example.mockbit.account;

import com.example.mockbit.account.application.TradingLock;
import com.example.mockbit.account.domain.Account;
import com.example.mockbit.account.domain.Position;
import com.example.mockbit.account.domain.repository.AccountRepository;
import com.example.mockbit.account.domain.repository.PositionRepository;
import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.market.domain.Market;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TradingLockTest {

    private static final Long USER_ID = 1L;

    @Mock
    private AccountRepository accountRepository;

    @Mock
    private PositionRepository positionRepository;

    @Mock
    private EntityManager entityManager;

    @InjectMocks
    private TradingLock tradingLock;

    @Test
    void 계좌를_먼저_잠그고_그다음_포지션을_잠근다() {
        Account account = new Account(null);
        Position position = new Position(null, Market.BTC);
        when(accountRepository.findByUserIdForUpdate(USER_ID)).thenReturn(Optional.of(account));
        when(positionRepository.findByUserIdAndMarket(USER_ID, Market.BTC)).thenReturn(Optional.of(position));

        TradingLock.LockedAccount locked = tradingLock.acquire(USER_ID, Market.BTC);

        assertThat(locked.account()).isSameAs(account);
        assertThat(locked.position()).isSameAs(position);
        InOrder order = inOrder(entityManager);
        order.verify(entityManager).refresh(account, LockModeType.PESSIMISTIC_WRITE);
        order.verify(entityManager).refresh(position, LockModeType.PESSIMISTIC_WRITE);
        verify(positionRepository, never()).saveAndFlush(any());
    }

    @Test
    void 처음_거래하는_종목이면_빈_포지션을_만든다() {
        when(accountRepository.findByUserIdForUpdate(USER_ID)).thenReturn(Optional.of(new Account(null)));
        when(positionRepository.findByUserIdAndMarket(USER_ID, Market.BTC)).thenReturn(Optional.empty());
        when(positionRepository.saveAndFlush(any(Position.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Position position = tradingLock.acquire(USER_ID, Market.BTC).position();

        assertThat(position.getMarket()).isEqualTo(Market.BTC);
        assertThat(position.hasPosition()).isFalse();
        verify(positionRepository).saveAndFlush(position);
    }

    @Test
    void 증거금만_바꿀_때는_계좌만_잠근다() {
        Account account = new Account(null);
        when(accountRepository.findByUserIdForUpdate(USER_ID)).thenReturn(Optional.of(account));

        assertThat(tradingLock.lockAccount(USER_ID)).isSameAs(account);

        verify(entityManager).refresh(account, LockModeType.PESSIMISTIC_WRITE);
        verify(positionRepository, never()).findByUserIdAndMarket(any(), any());
    }

    @Test
    void 계좌가_없으면_잠글_수_없다() {
        when(accountRepository.findByUserIdForUpdate(USER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> tradingLock.acquire(USER_ID, Market.BTC))
                .isInstanceOf(MockBitException.class)
                .extracting("errorCode").isEqualTo(MockbitErrorCode.ACCOUNT_NOT_FOUND);
    }
}
