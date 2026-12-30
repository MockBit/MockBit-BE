package com.example.mockbit.order.domain.repository;

import com.example.mockbit.order.domain.Order;

import java.util.List;
import java.util.Optional;

/**
 * 미체결 지정가 주문 저장소. 여기에 남아 있는 주문만 유효한 미체결 주문이다.
 * 증거금 차감·체결·취소와 같은 트랜잭션 안에서 쓴다.
 */
public interface LimitOrderRepository {

    /** 새 주문을 저장하고 발급한 주문 ID를 주문에 채운다. */
    void save(Order order);

    Optional<Order> findById(String orderId);

    List<Order> findByUserId(Long userId);

    List<Order> findAll();

    /**
     * 주문을 지운다. 체결과 취소가 동시에 일어나도 한쪽만 처리되도록,
     * 이 호출이 실제로 주문을 지웠을 때만 true를 돌려준다.
     */
    boolean delete(Order order);
}
