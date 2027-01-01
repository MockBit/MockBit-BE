package com.example.mockbit.account.application;

import com.example.mockbit.account.domain.repository.AccountRepository;
import com.example.mockbit.account.domain.repository.PositionRepository;
import com.example.mockbit.account.domain.repository.RealizedProfitRepository;
import com.example.mockbit.account.domain.repository.RechargeRepository;
import com.example.mockbit.account.infrastructure.LegacyBtcTableMigration;
import com.example.mockbit.common.support.AfterCommit;
import com.example.mockbit.order.application.PendingLimitOrderBook;
import com.example.mockbit.order.domain.Order;
import com.example.mockbit.order.domain.repository.LimitOrderRepository;
import com.example.mockbit.order.domain.repository.OrderResultRepository;
import com.example.mockbit.order.infrastructure.LimitOrderEventPublisher;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 회원 탈퇴 때 한 사용자의 거래 데이터(미체결 주문, 포지션, 거래·손익·충전 기록, 계좌)를 모두 지운다.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class AccountClosingService {

    private final AccountRepository accountRepository;
    private final PositionRepository positionRepository;
    private final RealizedProfitRepository realizedProfitRepository;
    private final RechargeRepository rechargeRepository;
    private final OrderResultRepository orderResultRepository;
    private final LimitOrderRepository limitOrderRepository;
    private final PendingLimitOrderBook orderBook;
    private final LimitOrderEventPublisher limitOrderEventPublisher;
    private final LegacyBtcTableMigration legacyBtcTable;

    /**
     * 맨 먼저 계좌 행을 잠가, 진행 중인 지정가 체결·청산과 겹치지 않게 한다.
     * 이 트랜잭션이 끝난 뒤에 그 사용자의 체결·청산을 시도하면 계좌가 없어 아무 일도 일어나지 않는다.
     */
    @Transactional
    public void closeAccount(Long userId) {
        var account = accountRepository.findByUserIdForUpdate(userId);

        List<Order> pendingOrders = limitOrderRepository.findByUserId(userId);
        pendingOrders.forEach(limitOrderRepository::delete);
        AfterCommit.run(() -> pendingOrders.forEach(order -> {
            orderBook.remove(order.getId());
            limitOrderEventPublisher.publishCancelled(order);
        }));

        orderResultRepository.deleteByUserId(userId);
        realizedProfitRepository.deleteByUserId(userId);
        rechargeRepository.deleteByUserId(userId);
        positionRepository.deleteByUserId(userId);
        legacyBtcTable.deleteByUserId(userId);

        // 사용자 행보다 먼저 지워지도록 바로 반영한다(외래 키).
        account.ifPresent(accountRepository::delete);
        accountRepository.flush();

        log.info("탈퇴하는 사용자의 거래 데이터를 지웠습니다. - User: {}, 미체결 주문: {}건", userId, pendingOrders.size());
    }
}
