package com.example.mockbit.community.domain.repository;

import com.example.mockbit.community.domain.Suspension;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

public interface SuspensionRepository extends JpaRepository<Suspension, Long> {

    /** 지금 효력이 있는 정지. 해제되지 않았고 아직 끝나지 않은 것 */
    @Query("""
            select s from Suspension s
            where s.userId = :userId and s.liftedAt is null and (s.endsAt is null or s.endsAt > :now)
            order by s.id desc
            """)
    List<Suspension> findActiveByUserId(@Param("userId") Long userId, @Param("now") Instant now);

    @Query("""
            select s from Suspension s
            where s.userId in :userIds and s.liftedAt is null and (s.endsAt is null or s.endsAt > :now)
            order by s.id desc
            """)
    List<Suspension> findActiveByUserIds(@Param("userIds") Collection<Long> userIds, @Param("now") Instant now);

    List<Suspension> findByUserIdOrderByIdDesc(Long userId);

    /* 관리자 목록. 최신순 */

    @Query("select s from Suspension s where s.id < :beforeId order by s.id desc")
    List<Suspension> findLatest(@Param("beforeId") long beforeId, Pageable pageable);

    @Query("""
            select s from Suspension s
            where s.id < :beforeId and s.liftedAt is null and (s.endsAt is null or s.endsAt > :now)
            order by s.id desc
            """)
    List<Suspension> findLatestActive(@Param("now") Instant now, @Param("beforeId") long beforeId, Pageable pageable);

    @Query("select count(s) from Suspension s where s.liftedAt is null and (s.endsAt is null or s.endsAt > :now)")
    long countActive(@Param("now") Instant now);

    @Modifying
    @Query("delete from Suspension s where s.userId = :userId")
    int deleteByUserId(@Param("userId") Long userId);
}
