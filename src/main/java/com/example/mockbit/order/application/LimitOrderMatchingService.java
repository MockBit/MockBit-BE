package com.example.mockbit.order.application;

import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.market.domain.Market;
import com.example.mockbit.order.domain.Order;
import com.example.mockbit.order.domain.repository.LimitOrderRepository;
import com.example.mockbit.order.infrastructure.LegacyLimitOrderMigration;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.List;

/**
 * 시세가 들어올 때마다 지정가 주문을 체결한다.
 * 주문마다 별도 트랜잭션으로 처리하므로 이 클래스에는 트랜잭션을 걸지 않는다.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class LimitOrderMatchingService {

    private final PendingLimitOrderBook orderBook;
    private final LimitOrderRepository limitOrderRepository;
    private final OrderResultService orderResultService;
    private final LegacyLimitOrderMigration legacyLimitOrderMigration;

    /**
     * 서버가 다시 떠도 저장소에 남아 있는 미체결 주문이 체결되도록 색인을 복구한다.
     * 예전 방식으로 Redis에만 남아 있는 주문이 있으면 먼저 DB로 옮긴다.
     */
    @EventListener(ApplicationReadyEvent.class)
    public void restorePendingOrders() {
        try {
            int moved = legacyLimitOrderMigration.migrate();
            if (moved > 0) {
                log.info("Redis에 있던 미체결 지정가 주문 {}건을 DB로 옮겼습니다.", moved);
            }
        } catch (Exception e) {
            log.error("Redis의 미체결 지정가 주문을 옮기지 못했습니다. - Error: {}", e.getMessage());
        }
        try {
            List<Order> orders = limitOrderRepository.findAll();
            int restored = 0;
            for (Order order : orders) {
                // 한 주문을 올리지 못해도 나머지 주문의 복구는 계속한다.
                try {
                    orderBook.add(order);
                    restored++;
                } catch (Exception e) {
                    log.error("미체결 지정가 주문을 복구하지 못했습니다. - Order: {}, Error: {}", order.getId(), e.getMessage());
                }
            }
            log.info("미체결 지정가 주문 {}건을 복구했습니다.", restored);
        } catch (Exception e) {
            log.error("미체결 지정가 주문을 복구하지 못했습니다. - Error: {}", e.getMessage());
        }
    }

    public void register(Order order) {
        orderBook.add(order);
    }

    public void unregister(String orderId) {
        orderBook.remove(orderId);
    }

    public void matchAndFill(Market market, BigDecimal currentPrice) {
        for (Order order : orderBook.pollReached(market, currentPrice)) {
            fill(order);
        }
    }

    /**
     * 주문 삭제와 잔고·포지션 변경은 한 트랜잭션이다. 도중에 실패하면 주문은 저장소에 그대로 남는다.
     */
    private void fill(Order order) {
        try {
            if (!orderResultService.fillLimitOrder(order)) {
                log.info("이미 취소되었거나 체결된 주문이라 건너뜁니다. - Order: {}", order.getId());
            }
        } catch (MockBitException e) {
            // 반대 포지션, 수량 부족처럼 다시 시도해도 체결될 수 없는 경우: 주문을 취소하고 증거금을 돌려준다.
            log.warn("지정가 주문을 체결할 수 없어 취소합니다. - Order: {}, User: {}, Reason: {}",
                    order.getId(), order.getUserId(), e.getMessage());
            reject(order, e.getMessage());
        } catch (Exception e) {
            log.error("지정가 주문 체결 중 오류가 발생해 다음 시세에 다시 시도합니다. - Order: {}, User: {}, Error: {}",
                    order.getId(), order.getUserId(), e.getMessage());
            retryLater(order);
        }
    }

    private void reject(Order order, String reason) {
        try {
            orderResultService.rejectLimitOrder(order, reason);
        } catch (Exception e) {
            log.error("체결할 수 없는 지정가 주문을 취소하지 못해 다음 시세에 다시 시도합니다. - Order: {}, User: {}, Error: {}",
                    order.getId(), order.getUserId(), e.getMessage());
            retryLater(order);
        }
    }

    /**
     * 다음 시세에 다시 시도하도록 색인에 되돌린다.
     * 그 사이 저장소에서 사라진 주문(회원 탈퇴 등)은 되돌리지 않는다. 되돌리면 체결도 취소도 못 한 채 계속 다시 시도하게 된다.
     */
    private void retryLater(Order order) {
        try {
            if (limitOrderRepository.findById(order.getId()).isEmpty()) {
                log.info("저장소에 없는 주문이라 다시 시도하지 않습니다. - Order: {}", order.getId());
                return;
            }
        } catch (Exception e) {
            log.warn("주문이 남아 있는지 확인하지 못해 색인에 되돌립니다. - Order: {}, Error: {}", order.getId(), e.getMessage());
        }
        orderBook.add(order);
    }
}
