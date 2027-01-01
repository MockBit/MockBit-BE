package com.example.mockbit.account.application;

import com.example.mockbit.account.domain.Account;
import com.example.mockbit.account.domain.ClosedPosition;
import com.example.mockbit.account.domain.Position;
import com.example.mockbit.account.domain.RealizedProfit;
import com.example.mockbit.account.domain.repository.AccountRepository;
import com.example.mockbit.account.domain.repository.PositionRepository;
import com.example.mockbit.account.domain.repository.RealizedProfitRepository;
import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.market.domain.Market;
import com.example.mockbit.user.domain.User;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;

@Service
@Slf4j
@RequiredArgsConstructor
public class AccountService {

    private final AccountRepository accountRepository;
    private final PositionRepository positionRepository;
    private final RealizedProfitRepository realizedProfitRepository;
    private final TradingLock tradingLock;

    /**
     * 가입한 사용자의 계좌와 종목별 빈 포지션을 만든다.
     * 가입 뒤에 추가된 종목의 포지션은 그 종목을 처음 거래할 때 만들어진다(TradingLock).
     */
    @Transactional
    public void createAccountForUser(User user) {
        accountRepository.save(new Account(user));
        for (Market market : Market.values()) {
            positionRepository.save(new Position(user, market));
        }
    }

    public Account getAccountByUserId(Long userId) {
        return accountRepository.findByUserId(userId)
                .orElseThrow(() -> new MockBitException(MockbitErrorCode.ACCOUNT_NOT_FOUND));
    }

    public BigDecimal getBalanceByUserId(Long userId) {
        return getAccountByUserId(userId).getBalance();
    }

    /**
     * 같은 종목에 반대 방향 포지션을 이미 들고 있으면 진입할 수 없다.
     * 주문 접수처럼 뒤이어 잔고를 바꿀 때는 잠금을 먼저 잡고 부른다.
     */
    public void validatePositionOpenable(Long userId, Market market, String side) {
        boolean opposite = positionRepository.findByUserIdAndMarket(userId, market)
                .map(position -> position.isOppositeTo(side))
                .orElse(false);
        if (opposite) {
            throw new MockBitException(MockbitErrorCode.ALREADY_IN_POSITION);
        }
    }

    /**
     * 지정가 매수 주문 접수 시 증거금을 미리 차감한다.
     */
    @Transactional
    public void reserveMargin(Long userId, BigDecimal margin) {
        tradingLock.lockAccount(userId).deductBalance(margin);
    }

    /**
     * 지정가 매수 주문이 취소되거나 체결에 실패했을 때 미리 차감한 증거금을 돌려준다.
     */
    @Transactional
    public void releaseMargin(Long userId, BigDecimal margin) {
        tradingLock.lockAccount(userId).refundBalance(margin);
    }

    /**
     * 시장가 매수: 증거금을 차감하고 곧바로 포지션에 진입한다.
     *
     * @return 체결된 수량
     */
    @Transactional
    public BigDecimal buyAtMarket(Long userId, Market market, BigDecimal margin, BigDecimal price, int leverage, String side) {
        TradingLock.LockedAccount locked = tradingLock.acquire(userId, market);
        Position position = locked.position();
        if (position.isOppositeTo(side)) {
            throw new MockBitException(MockbitErrorCode.ALREADY_IN_POSITION);
        }
        locked.account().deductBalance(margin);
        return position.increase(side, margin, price, leverage);
    }

    /**
     * 지정가 매수 체결: 증거금은 주문 접수 때 이미 차감했으므로 포지션만 반영한다.
     *
     * @return 체결된 수량
     */
    @Transactional
    public BigDecimal openReservedPosition(Long userId, Market market, BigDecimal margin, BigDecimal price, int leverage, String side) {
        return tradingLock.acquire(userId, market).position().increase(side, margin, price, leverage);
    }

    /**
     * 매도 체결: 포지션을 줄이고 증거금 + 실현 손익을 잔고로 돌려준다. 실현 손익은 기록으로 남긴다.
     *
     * @param expectedSide 주문 당시 포지션 방향. null이 아니면 현재 방향과 같을 때만 체결한다.
     * @return 닫은 수량, 묶여 있던 증거금, 잔고에 더해진 금액
     */
    @Transactional
    public ClosedPosition closePosition(Long userId, Market market, BigDecimal quantity, BigDecimal price, String expectedSide) {
        TradingLock.LockedAccount locked = tradingLock.acquire(userId, market);
        Position position = locked.position();
        if (expectedSide != null && position.isOppositeTo(expectedSide)) {
            throw new MockBitException(MockbitErrorCode.ALREADY_IN_POSITION);
        }
        ClosedPosition closed = position.reduce(quantity, price);
        locked.account().refundBalance(closed.settlement());
        realizedProfitRepository.save(RealizedProfit.ofSell(userId, closed, Instant.now()));
        return closed;
    }
}
