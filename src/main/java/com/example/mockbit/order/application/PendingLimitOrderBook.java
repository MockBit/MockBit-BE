package com.example.mockbit.order.application;

import com.example.mockbit.order.domain.Order;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 체결을 기다리는 지정가 주문의 메모리 색인.
 * 주문의 원본은 LimitOrderRepository이고, 이 색인은 시세가 들어올 때 체결 후보를 빨리 찾기 위한 것이다.
 * Kafka 리스너 스레드 여러 개가 접근하므로 모든 메서드를 동기화한다.
 */
@Component
public class PendingLimitOrderBook {

    private final Map<String, Order> orders = new LinkedHashMap<>();

    public synchronized void add(Order order) {
        orders.put(order.getId(), order);
    }

    public synchronized void remove(String orderId) {
        orders.remove(orderId);
    }

    /**
     * 현재 시세가 주문 가격에 닿은 주문을 색인에서 꺼내 접수 순서대로 돌려준다.
     */
    public synchronized List<Order> pollReached(BigDecimal currentPrice) {
        List<Order> reached = new ArrayList<>();
        Iterator<Order> iterator = orders.values().iterator();
        while (iterator.hasNext()) {
            Order order = iterator.next();
            if (order.isReachedBy(currentPrice)) {
                reached.add(order);
                iterator.remove();
            }
        }
        return reached;
    }

    public synchronized int size() {
        return orders.size();
    }
}
