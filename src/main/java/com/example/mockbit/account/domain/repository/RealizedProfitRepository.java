package com.example.mockbit.account.domain.repository;

import com.example.mockbit.account.domain.RealizedProfit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

@Repository
public interface RealizedProfitRepository extends JpaRepository<RealizedProfit, Long> {

    /** 기준 시각 이후에 포지션을 닫은 사용자별 실현 손익 합계와 건수 */
    @Query("""
            SELECT r.userId AS userId, SUM(r.profitAmount) AS profitAmount, COUNT(r) AS tradeCount
            FROM RealizedProfit r
            WHERE r.closedAt >= :from
            GROUP BY r.userId
            """)
    List<UserProfitSummary> sumByUserSince(@Param("from") Instant from);

    interface UserProfitSummary {
        Long getUserId();

        BigDecimal getProfitAmount();

        long getTradeCount();
    }

    /** 한 사용자의 실현 손익을 닫힌 순서대로 읽는다. */
    List<RealizedProfit> findByUserIdAndClosedAtGreaterThanEqualOrderByClosedAtAsc(Long userId, Instant from);

    @Modifying
    @Query("DELETE FROM RealizedProfit r WHERE r.userId = :userId")
    int deleteByUserId(@Param("userId") Long userId);
}
