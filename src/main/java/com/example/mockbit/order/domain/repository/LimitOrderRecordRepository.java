package com.example.mockbit.order.domain.repository;

import com.example.mockbit.order.domain.LimitOrderRecord;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

public interface LimitOrderRecordRepository extends JpaRepository<LimitOrderRecord, Long> {

    List<LimitOrderRecord> findByUserIdOrderByIdAsc(Long userId);

    List<LimitOrderRecord> findAllByOrderByIdAsc();

    boolean existsByLegacyKey(String legacyKey);

    /** 지운 행 수를 돌려준다. 체결과 취소가 겹쳐도 한쪽만 1을 받는다. */
    @Transactional
    @Modifying
    @Query("DELETE FROM LimitOrderRecord o WHERE o.id = :id")
    int deleteByOrderId(@Param("id") Long id);
}
