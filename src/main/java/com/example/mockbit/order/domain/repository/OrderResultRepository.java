package com.example.mockbit.order.domain.repository;

import com.example.mockbit.order.domain.OrderResult;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface OrderResultRepository extends JpaRepository<OrderResult, Long> {

    /** 한 사용자의 체결 기록을 최신순으로 한 페이지 읽는다. */
    Page<OrderResult> findByUserIdOrderByIdDesc(Long userId, Pageable pageable);
}
