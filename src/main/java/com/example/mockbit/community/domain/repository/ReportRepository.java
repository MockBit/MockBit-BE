package com.example.mockbit.community.domain.repository;

import com.example.mockbit.community.domain.Report;
import com.example.mockbit.community.domain.ReportStatus;
import com.example.mockbit.community.domain.ReportTargetType;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ReportRepository extends JpaRepository<Report, Long> {

    /** 두 관리자가 같은 신고를 동시에 처리하지 못하게 신고 행을 잠그고 읽는다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from Report r where r.id = :id")
    Optional<Report> findByIdForUpdate(@Param("id") Long id);

    boolean existsByReporterIdAndTargetTypeAndTargetIdAndStatus(
            Long reporterId, ReportTargetType targetType, Long targetId, ReportStatus status);

    /** 같은 대상에 대한 다른 신고 가운데 아직 검토를 기다리는 것 */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select r from Report r
            where r.targetType = :targetType and r.targetId = :targetId and r.status = :status and r.id <> :exceptId
            order by r.id
            """)
    List<Report> findOthersOnSameTargetForUpdate(
            @Param("targetType") ReportTargetType targetType, @Param("targetId") Long targetId,
            @Param("status") ReportStatus status, @Param("exceptId") Long exceptId);

    /* 관리자 목록. 최신순 */

    @Query("select r from Report r where r.id < :beforeId order by r.id desc")
    List<Report> findLatest(@Param("beforeId") long beforeId, Pageable pageable);

    @Query("select r from Report r where r.status = :status and r.id < :beforeId order by r.id desc")
    List<Report> findLatestByStatus(
            @Param("status") ReportStatus status, @Param("beforeId") long beforeId, Pageable pageable);

    long countByStatus(ReportStatus status);

    /** 결과의 한 줄은 [사용자 번호, 그 사용자가 받은 신고 수] */
    @Query("select r.targetUserId, count(r) from Report r where r.targetUserId in :userIds group by r.targetUserId")
    List<Object[]> countByTargetUserIds(@Param("userIds") Collection<Long> userIds);

    /* 회원 탈퇴 */

    @Modifying
    @Query("delete from Report r where r.reporterId = :userId or r.targetUserId = :userId")
    int deleteAllInvolving(@Param("userId") Long userId);
}
