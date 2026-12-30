package com.example.mockbit.order.support;

import com.example.mockbit.order.domain.Order;
import com.example.mockbit.order.domain.repository.LimitOrderRepository;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * 테스트용 미체결 주문 저장소.
 */
public class InMemoryLimitOrderRepository implements LimitOrderRepository {

    private final Map<String, Order> orders = new LinkedHashMap<>();
    private long sequence = 0;

    @Override
    public void save(Order order) {
        if (order.getId() == null) {
            order.setId(String.valueOf(++sequence));
        }
        orders.put(order.getId(), order);
    }

    @Override
    public Optional<Order> findById(String orderId) {
        return Optional.ofNullable(orders.get(orderId));
    }

    @Override
    public List<Order> findByUserId(Long userId) {
        return orders.values().stream()
                .filter(order -> Objects.equals(order.getUserId(), userId))
                .toList();
    }

    @Override
    public List<Order> findAll() {
        return new ArrayList<>(orders.values());
    }

    @Override
    public boolean delete(Order order) {
        return orders.remove(order.getId()) != null;
    }
}
