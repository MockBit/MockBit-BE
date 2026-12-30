package com.example.mockbit.account.application;

import com.example.mockbit.account.application.response.RechargeAppResponse;
import com.example.mockbit.account.application.response.RechargeStatusAppResponse;
import com.example.mockbit.account.domain.Account;
import com.example.mockbit.account.domain.Recharge;
import com.example.mockbit.account.domain.repository.AccountRepository;
import com.example.mockbit.account.domain.repository.RechargeRepository;
import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.common.properties.RechargeProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.ZonedDateTime;

/**
 * 광고 시청 보상으로 예수금을 충전한다.
 * 지금은 광고 시청 여부를 확인하지 않고 하루 횟수만 제한한다.
 * 실제 광고를 붙이면 {@link #recharge(Long)} 앞에서 광고사의 시청 완료 확인을 검증해야 한다.
 */
@Service
@Slf4j
@RequiredArgsConstructor
@EnableConfigurationProperties(RechargeProperties.class)
public class RechargeService {

    private final AccountRepository accountRepository;
    private final RechargeRepository rechargeRepository;
    private final RechargeProperties rechargeProperties;
    private final Clock clock;

    @Transactional(readOnly = true)
    public RechargeStatusAppResponse getStatus(Long userId) {
        return new RechargeStatusAppResponse(
                rechargeProperties.amount().toPlainString(),
                rechargeProperties.dailyLimit(),
                remainingCount(userId)
        );
    }

    @Transactional
    public RechargeAppResponse recharge(Long userId) {
        // 같은 사용자의 동시 요청이 하루 한도를 넘기지 못하도록 계좌 행을 잠근 뒤 횟수를 센다.
        Account account = accountRepository.findByUserIdForUpdate(userId)
                .orElseThrow(() -> new MockBitException(MockbitErrorCode.ACCOUNT_NOT_FOUND));

        int remainingCount = remainingCount(userId);
        if (remainingCount <= 0) {
            throw new MockBitException(MockbitErrorCode.RECHARGE_LIMIT_EXCEEDED);
        }

        account.recharge(rechargeProperties.amount());
        rechargeRepository.save(new Recharge(userId, rechargeProperties.amount(), clock.instant()));
        log.info("예수금을 충전했습니다. - User: {}, Amount: {}", userId, rechargeProperties.amount().toPlainString());

        return new RechargeAppResponse(
                account.getBalance().toPlainString(),
                rechargeProperties.amount().toPlainString(),
                remainingCount - 1
        );
    }

    private int remainingCount(Long userId) {
        long usedToday = rechargeRepository.countByUserIdAndRechargedAtGreaterThanEqual(userId, startOfToday());
        return (int) Math.max(0, rechargeProperties.dailyLimit() - usedToday);
    }

    private Instant startOfToday() {
        ZonedDateTime now = ZonedDateTime.now(clock);
        return now.toLocalDate().atStartOfDay(now.getZone()).toInstant();
    }
}
