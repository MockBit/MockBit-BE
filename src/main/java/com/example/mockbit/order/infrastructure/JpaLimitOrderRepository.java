package com.example.mockbit.order.infrastructure;

import com.example.mockbit.order.domain.LimitOrderRecord;
import com.example.mockbit.order.domain.Order;
import com.example.mockbit.order.domain.repository.LimitOrderRecordRepository;
import com.example.mockbit.order.domain.repository.LimitOrderRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * 미체결 지정가 주문을 DB에 둔다. 잔고 변경과 같은 트랜잭션에 묶인다.
 */
@Primary
@Repository
@RequiredArgsConstructor
public class JpaLimitOrderRepository implements LimitOrderRepository {

    private final LimitOrderRecordRepository recordRepository;

    @Override
    public void save(Order order) {
        LimitOrderRecord saved = recordRepository.save(LimitOrderRecord.from(order));
        order.setId(String.valueOf(saved.getId()));
    }

    @Override
    public Optional<Order> findById(String orderId) {
        return parseId(orderId).flatMap(recordRepository::findById).map(LimitOrderRecord::toOrder);
    }

    @Override
    public List<Order> findByUserId(Long userId) {
        return recordRepository.findByUserIdOrderByIdAsc(userId).stream().map(LimitOrderRecord::toOrder).toList();
    }

    @Override
    public List<Order> findAll() {
        return recordRepository.findAllByOrderByIdAsc().stream().map(LimitOrderRecord::toOrder).toList();
    }

    @Override
    public boolean delete(Order order) {
        return parseId(order.getId()).map(id -> recordRepository.deleteByOrderId(id) > 0).orElse(false);
    }

    private Optional<Long> parseId(String orderId) {
        try {
            return Optional.of(Long.parseLong(orderId));
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }
}
