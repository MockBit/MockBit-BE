package com.example.mockbit.order.domain.repository;

import java.util.List;
import java.time.Instant;
import com.example.mockbit.order.domain.OrderResult;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface OrderResultRepository extends JpaRepository<OrderResult, Long> {

    /** 한 사용자의 체결 기록을 최신순으로 한 페이지 읽는다. */
    Page<OrderResult> findByUserIdOrderByIdDesc(Long userId, Pageable pageable);

    @Modifying
    @Query("DELETE FROM OrderResult o WHERE o.userId = :userId")
    int deleteByUserId(@Param("userId") Long userId);

    /** 이용 통계: 이 시각 이후에 만들어진 것들의 만든 시각 */
    @Query("select e.createdAt from OrderResult e where e.createdAt >= :from")
    List<Instant> findCreatedAtSince(@Param("from") Instant from);
}
