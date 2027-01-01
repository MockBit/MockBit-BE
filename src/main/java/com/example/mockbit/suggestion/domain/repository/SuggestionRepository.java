package com.example.mockbit.suggestion.domain.repository;

import com.example.mockbit.suggestion.domain.Suggestion;
import com.example.mockbit.suggestion.domain.SuggestionStatus;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;

public interface SuggestionRepository extends JpaRepository<Suggestion, Long> {

    /* 관리자 목록. 최신순 */

    @Query("select s from Suggestion s where s.id < :beforeId order by s.id desc")
    List<Suggestion> findLatest(@Param("beforeId") long beforeId, Pageable pageable);

    @Query("select s from Suggestion s where s.status = :status and s.id < :beforeId order by s.id desc")
    List<Suggestion> findLatestByStatus(
            @Param("status") SuggestionStatus status, @Param("beforeId") long beforeId, Pageable pageable);

    long countByStatus(SuggestionStatus status);

    /* 보낸 사람 본인의 목록. 최신순 */

    @Query("select s from Suggestion s where s.userId = :userId and s.id < :beforeId order by s.id desc")
    List<Suggestion> findLatestByUserId(
            @Param("userId") Long userId, @Param("beforeId") long beforeId, Pageable pageable);

    /** 한 사용자가 그 시각 이후에 보낸 건의 수 */
    @Query("select count(s) from Suggestion s where s.userId = :userId and s.createdAt >= :since")
    long countByUserIdSince(@Param("userId") Long userId, @Param("since") Instant since);

    /* 회원 탈퇴 */

    @Modifying
    @Query("delete from Suggestion s where s.userId = :userId")
    int deleteByUserId(@Param("userId") Long userId);
}
