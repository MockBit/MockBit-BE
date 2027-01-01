package com.example.mockbit.community.domain.repository;

import com.example.mockbit.community.domain.Follow;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface FollowRepository extends JpaRepository<Follow, Long> {

    boolean existsByFollowerIdAndFolloweeId(Long followerId, Long followeeId);

    /** 이 사용자가 팔로우하는 사람 수 */
    long countByFollowerId(Long followerId);

    /** 이 사용자를 팔로우하는 사람 수 */
    long countByFolloweeId(Long followeeId);

    /** 이 사용자를 팔로우하는 사람들. 최근에 팔로우한 순서 */
    @Query("select f from Follow f where f.followeeId = :userId and f.id < :beforeId order by f.id desc")
    List<Follow> findFollowersOf(@Param("userId") Long userId, @Param("beforeId") long beforeId, Pageable pageable);

    /** 이 사용자가 팔로우하는 사람들. 최근에 팔로우한 순서 */
    @Query("select f from Follow f where f.followerId = :userId and f.id < :beforeId order by f.id desc")
    List<Follow> findFollowingsOf(@Param("userId") Long userId, @Param("beforeId") long beforeId, Pageable pageable);

    /** 주어진 사용자 가운데 followerId가 팔로우하고 있는 사용자의 번호 */
    @Query("select f.followeeId from Follow f where f.followerId = :followerId and f.followeeId in :userIds")
    List<Long> findFolloweeIdsAmong(@Param("followerId") Long followerId, @Param("userIds") Collection<Long> userIds);

    @Modifying
    @Query("delete from Follow f where f.followerId = :followerId and f.followeeId = :followeeId")
    int deleteByFollowerIdAndFolloweeId(@Param("followerId") Long followerId, @Param("followeeId") Long followeeId);

    /** 이 사용자가 한 팔로우와 받은 팔로우를 모두 지운다. */
    @Modifying
    @Query("delete from Follow f where f.followerId = :userId or f.followeeId = :userId")
    int deleteAllInvolving(@Param("userId") Long userId);
}
