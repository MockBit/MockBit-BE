package com.example.mockbit.account.application;

import com.example.mockbit.account.domain.Account;
import com.example.mockbit.account.domain.Position;
import com.example.mockbit.account.domain.repository.AccountRepository;
import com.example.mockbit.account.domain.repository.PositionRepository;
import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.market.domain.Market;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 한 사용자의 잔고·포지션 변경을 한 번에 하나씩만 처리하게 한다.
 * 주문 요청(HTTP)과 시세 처리(지정가 체결, 청산)가 같은 계좌를 동시에 고치면 한쪽 변경이 사라지므로,
 * 잔고나 포지션을 바꾸는 트랜잭션은 맨 먼저 이 잠금을 잡는다.
 * 잔고는 모든 종목이 함께 쓰므로, 어느 종목을 거래하든 계좌 행 하나로 줄을 세운다.
 */
@Component
@RequiredArgsConstructor
public class TradingLock {

    private final AccountRepository accountRepository;
    private final PositionRepository positionRepository;
    private final EntityManager entityManager;

    /**
     * 계좌 행을 잠그고 최신 값을 돌려준다. 반드시 트랜잭션 안에서 부른다.
     * 잠그기 전에 읽어 둔 값이 남아 있을 수 있으므로 잠근 뒤 다시 읽는다.
     */
    public Account lockAccount(Long userId) {
        Account account = accountRepository.findByUserIdForUpdate(userId)
                .orElseThrow(() -> new MockBitException(MockbitErrorCode.ACCOUNT_NOT_FOUND));
        entityManager.refresh(account, LockModeType.PESSIMISTIC_WRITE);
        return account;
    }

    /**
     * 계좌와 한 종목의 포지션 행을 잠그고 최신 값을 돌려준다. 잠금 순서는 항상 계좌 → 포지션이다.
     * 그 종목을 처음 거래하는 사용자면 빈 포지션 행을 만든다. 계좌 잠금을 잡고 있어 같은 사용자의 다른 요청과 겹치지 않는다.
     */
    public LockedAccount acquire(Long userId, Market market) {
        Account account = lockAccount(userId);
        Position position = positionRepository.findByUserIdAndMarket(userId, market).orElse(null);
        if (position == null) {
            position = positionRepository.saveAndFlush(new Position(account.getUser(), market));
        } else {
            entityManager.refresh(position, LockModeType.PESSIMISTIC_WRITE);
        }
        return new LockedAccount(account, position);
    }

    public record LockedAccount(Account account, Position position) {
    }
}
