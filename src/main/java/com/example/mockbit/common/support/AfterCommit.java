package com.example.mockbit.common.support;

import lombok.extern.slf4j.Slf4j;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * 알림 전송이나 메모리 색인 갱신처럼, DB 변경이 확정된 뒤에만 해야 하는 일을 미룬다.
 * 트랜잭션이 없으면 곧바로 실행한다. 미룬 일이 실패해도 이미 확정된 변경에는 영향을 주지 않는다.
 */
@Slf4j
public final class AfterCommit {

    private AfterCommit() {
    }

    public static void run(Runnable action) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            runSafely(action);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                runSafely(action);
            }
        });
    }

    private static void runSafely(Runnable action) {
        try {
            action.run();
        } catch (Exception e) {
            log.error("커밋 후 처리에 실패했습니다. - Error: {}", e.getMessage(), e);
        }
    }
}
