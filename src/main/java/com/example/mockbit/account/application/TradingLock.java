package com.example.mockbit.account.application;

import com.example.mockbit.account.domain.Account;
import com.example.mockbit.account.domain.Btc;
import com.example.mockbit.account.domain.repository.AccountRepository;
import com.example.mockbit.account.domain.repository.BtcRepository;
import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 한 사용자의 잔고·포지션 변경을 한 번에 하나씩만 처리하게 한다.
 * 주문 요청(HTTP)과 시세 처리(지정가 체결, 청산)가 같은 계좌를 동시에 고치면 한쪽 변경이 사라지므로,
 * 잔고나 포지션을 바꾸는 트랜잭션은 맨 먼저 이 잠금을 잡는다.
 */
@Component
@RequiredArgsConstructor
public class TradingLock {

    private final AccountRepository accountRepository;
    private final BtcRepository btcRepository;
    private final EntityManager entityManager;

    /**
     * 계좌와 포지션 행을 잠그고 최신 값을 돌려준다. 반드시 트랜잭션 안에서 부른다.
     * 잠그기 전에 읽어 둔 값이 남아 있을 수 있으므로 잠근 뒤 다시 읽는다.
     * 잠금 순서는 항상 계좌 → 포지션이다.
     */
    public LockedAccount acquire(Long userId) {
        Account account = accountRepository.findByUserIdForUpdate(userId)
                .orElseThrow(() -> new MockBitException(MockbitErrorCode.ACCOUNT_NOT_FOUND));
        entityManager.refresh(account, LockModeType.PESSIMISTIC_WRITE);
        Btc btc = btcRepository.findByUserId(userId)
                .orElseThrow(() -> new MockBitException(MockbitErrorCode.BTC_NOT_FOUND));
        entityManager.refresh(btc, LockModeType.PESSIMISTIC_WRITE);
        return new LockedAccount(account, btc);
    }

    public record LockedAccount(Account account, Btc btc) {
    }
}
