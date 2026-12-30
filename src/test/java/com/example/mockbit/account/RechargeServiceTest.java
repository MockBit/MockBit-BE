package com.example.mockbit.account;

import com.example.mockbit.account.application.RechargeService;
import com.example.mockbit.account.application.response.RechargeAppResponse;
import com.example.mockbit.account.application.response.RechargeStatusAppResponse;
import com.example.mockbit.account.domain.Account;
import com.example.mockbit.account.domain.Recharge;
import com.example.mockbit.account.domain.repository.AccountRepository;
import com.example.mockbit.account.domain.repository.RechargeRepository;
import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.common.properties.RechargeProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RechargeServiceTest {

    private static final Long USER_ID = 1L;
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    // 한국 시간 2026-12-30 09:30. 하루의 시작은 UTC로 2026-12-29 15:00이다.
    private static final Instant NOW = Instant.parse("2026-12-30T00:30:00Z");
    private static final Instant START_OF_TODAY = Instant.parse("2026-12-29T15:00:00Z");

    private AccountRepository accountRepository;
    private RechargeRepository rechargeRepository;
    private RechargeService rechargeService;
    private Account account;

    @BeforeEach
    void setUp() {
        accountRepository = mock(AccountRepository.class);
        rechargeRepository = mock(RechargeRepository.class);
        account = new Account(null); // 초기 잔고 1,000만 원
        when(accountRepository.findByUserIdForUpdate(USER_ID)).thenReturn(Optional.of(account));
        rechargeService = new RechargeService(
                accountRepository,
                rechargeRepository,
                new RechargeProperties(new BigDecimal("1000000"), 5),
                Clock.fixed(NOW, SEOUL)
        );
    }

    private void usedToday(long count) {
        when(rechargeRepository.countByUserIdAndRechargedAtGreaterThanEqual(USER_ID, START_OF_TODAY)).thenReturn(count);
    }

    @Test
    void 충전하면_잔고가_늘고_기록이_남는다() {
        usedToday(0);

        RechargeAppResponse response = rechargeService.recharge(USER_ID);

        assertThat(account.getBalance()).isEqualByComparingTo("11000000");
        assertThat(new BigDecimal(response.balance())).isEqualByComparingTo("11000000");
        assertThat(response.rechargedAmount()).isEqualTo("1000000");
        assertThat(response.remainingCount()).isEqualTo(4);

        ArgumentCaptor<Recharge> captor = ArgumentCaptor.forClass(Recharge.class);
        verify(rechargeRepository).save(captor.capture());
        assertThat(captor.getValue().getUserId()).isEqualTo(USER_ID);
        assertThat(captor.getValue().getAmount()).isEqualByComparingTo("1000000");
        assertThat(captor.getValue().getRechargedAt()).isEqualTo(NOW);
    }

    @Test
    void 하루_한도의_마지막_한_번까지는_충전된다() {
        usedToday(4);

        RechargeAppResponse response = rechargeService.recharge(USER_ID);

        assertThat(response.remainingCount()).isZero();
        assertThat(account.getBalance()).isEqualByComparingTo("11000000");
    }

    @Test
    void 하루_한도를_다_쓰면_충전할_수_없다() {
        usedToday(5);

        assertThatThrownBy(() -> rechargeService.recharge(USER_ID))
                .isInstanceOf(MockBitException.class)
                .extracting("errorCode").isEqualTo(MockbitErrorCode.RECHARGE_LIMIT_EXCEEDED);

        assertThat(account.getBalance()).isEqualByComparingTo("10000000");
        verify(rechargeRepository, never()).save(any(Recharge.class));
    }

    @Test
    void 횟수는_한국_시간_0시부터_센다() {
        usedToday(2);

        RechargeStatusAppResponse status = rechargeService.getStatus(USER_ID);

        assertThat(status.amount()).isEqualTo("1000000");
        assertThat(status.dailyLimit()).isEqualTo(5);
        assertThat(status.remainingCount()).isEqualTo(3);
        verify(rechargeRepository).countByUserIdAndRechargedAtGreaterThanEqual(eq(USER_ID), eq(START_OF_TODAY));
    }

    @Test
    void 계좌가_없으면_충전할_수_없다() {
        when(accountRepository.findByUserIdForUpdate(USER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> rechargeService.recharge(USER_ID))
                .isInstanceOf(MockBitException.class)
                .extracting("errorCode").isEqualTo(MockbitErrorCode.ACCOUNT_NOT_FOUND);
    }
}
