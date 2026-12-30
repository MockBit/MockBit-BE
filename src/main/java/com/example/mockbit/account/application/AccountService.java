package com.example.mockbit.account.application;

import com.example.mockbit.account.domain.Account;
import com.example.mockbit.account.domain.Btc;
import com.example.mockbit.account.domain.ClosedPosition;
import com.example.mockbit.account.domain.RealizedProfit;
import com.example.mockbit.account.domain.repository.AccountRepository;
import com.example.mockbit.account.domain.repository.BtcRepository;
import com.example.mockbit.account.domain.repository.RealizedProfitRepository;
import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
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
    private final BtcRepository btcRepository;
    private final RealizedProfitRepository realizedProfitRepository;
    private final TradingLock tradingLock;

    @Transactional
    public void createAccountForUser(User user) {
        Account account = new Account(user);
        Btc btc = new Btc(user);
        accountRepository.save(account);
        btcRepository.save(btc);
    }

    public Account getAccountByUserId(Long userId) {
        return accountRepository.findByUserId(userId)
                .orElseThrow(() -> new MockBitException(MockbitErrorCode.ACCOUNT_NOT_FOUND));
    }

    public BigDecimal getBalanceByUserId(Long userId) {
        return getAccountByUserId(userId).getBalance();
    }

    /**
     * 반대 포지션을 이미 들고 있으면 진입할 수 없다. 주문 접수처럼 뒤이어 잔고를 바꿀 때는 잠금을 먼저 잡고 부른다.
     */
    public void validatePositionOpenable(Long userId, String position) {
        if (getBtcByUserId(userId).isOppositeTo(position)) {
            throw new MockBitException(MockbitErrorCode.ALREADY_IN_POSITION);
        }
    }

    /**
     * 지정가 매수 주문 접수 시 증거금을 미리 차감한다.
     */
    @Transactional
    public void reserveMargin(Long userId, BigDecimal margin) {
        tradingLock.acquire(userId).account().deductBalance(margin);
    }

    /**
     * 지정가 매수 주문이 취소되거나 체결에 실패했을 때 미리 차감한 증거금을 돌려준다.
     */
    @Transactional
    public void releaseMargin(Long userId, BigDecimal margin) {
        tradingLock.acquire(userId).account().refundBalance(margin);
    }

    /**
     * 시장가 매수: 증거금을 차감하고 곧바로 포지션에 진입한다.
     *
     * @return 체결된 BTC 수량
     */
    @Transactional
    public BigDecimal buyAtMarket(Long userId, BigDecimal margin, BigDecimal price, int leverage, String position) {
        TradingLock.LockedAccount locked = tradingLock.acquire(userId);
        Btc btc = locked.btc();
        if (btc.isOppositeTo(position)) {
            throw new MockBitException(MockbitErrorCode.ALREADY_IN_POSITION);
        }
        locked.account().deductBalance(margin);
        return btc.increase(position, margin, price, leverage);
    }

    /**
     * 지정가 매수 체결: 증거금은 주문 접수 때 이미 차감했으므로 포지션만 반영한다.
     *
     * @return 체결된 BTC 수량
     */
    @Transactional
    public BigDecimal openReservedPosition(Long userId, BigDecimal margin, BigDecimal price, int leverage, String position) {
        return tradingLock.acquire(userId).btc().increase(position, margin, price, leverage);
    }

    /**
     * 매도 체결: 포지션을 줄이고 증거금 + 실현 손익을 원화 잔고로 돌려준다. 실현 손익은 기록으로 남긴다.
     *
     * @param expectedPosition 주문 당시 포지션. null이 아니면 현재 포지션과 같을 때만 체결한다.
     * @return 닫은 수량, 묶여 있던 증거금, 잔고에 더해진 원화
     */
    @Transactional
    public ClosedPosition closePosition(Long userId, BigDecimal btcAmount, BigDecimal price, String expectedPosition) {
        TradingLock.LockedAccount locked = tradingLock.acquire(userId);
        Btc btc = locked.btc();
        if (expectedPosition != null && btc.isOppositeTo(expectedPosition)) {
            throw new MockBitException(MockbitErrorCode.ALREADY_IN_POSITION);
        }
        ClosedPosition closed = btc.reduce(btcAmount, price);
        locked.account().refundBalance(closed.settlement());
        realizedProfitRepository.save(RealizedProfit.ofSell(userId, closed, Instant.now()));
        return closed;
    }

    private Btc getBtcByUserId(Long userId) {
        return btcRepository.findByUserId(userId)
                .orElseThrow(() -> new MockBitException(MockbitErrorCode.BTC_NOT_FOUND));
    }
}
