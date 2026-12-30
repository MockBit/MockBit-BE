package com.example.mockbit.order.infrastructure;

import com.example.mockbit.order.domain.LimitOrderRecord;
import com.example.mockbit.order.domain.Order;
import com.example.mockbit.order.domain.repository.LimitOrderRecordRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 예전에 Redis에만 저장하던 미체결 지정가 주문을 DB로 옮긴다.
 * 이미 옮긴 주문은 다시 넣지 않으므로 여러 번 실행해도 된다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class LegacyLimitOrderMigration {

    private final RedisLimitOrderRepository redisRepository;
    private final LimitOrderRecordRepository recordRepository;

    public int migrate() {
        int moved = 0;
        for (Order order : redisRepository.findAll()) {
            try {
                String legacyKey = "redis:" + order.getId() + ":" + order.getOrderedAt();
                if (!recordRepository.existsByLegacyKey(legacyKey)) {
                    recordRepository.save(LimitOrderRecord.from(order, legacyKey));
                    moved++;
                }
                redisRepository.delete(order);
            } catch (Exception e) {
                log.error("Redis의 미체결 주문을 옮기지 못했습니다. - Order: {}, Error: {}", order.getId(), e.getMessage());
            }
        }
        return moved;
    }
}
