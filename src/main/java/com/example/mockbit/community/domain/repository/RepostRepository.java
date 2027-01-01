package com.example.mockbit.community.domain.repository;

import com.example.mockbit.community.domain.Repost;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface RepostRepository extends JpaRepository<Repost, Long> {

    boolean existsByPostIdAndUserId(Long postId, Long userId);

    /** 주어진 글 가운데 이 사용자가 리포스트한 글의 번호 */
    @Query("select r.postId from Repost r where r.userId = :userId and r.postId in :postIds")
    List<Long> findRepostedPostIds(@Param("userId") Long userId, @Param("postIds") Collection<Long> postIds);

    /** 한 사용자의 리포스트를 최근 것부터 읽는다. */
    @Query("select r from Repost r where r.userId = :userId and r.id < :beforeId order by r.id desc")
    List<Repost> findLatestByUser(@Param("userId") Long userId, @Param("beforeId") long beforeId, Pageable pageable);

    @Modifying
    @Query("delete from Repost r where r.postId = :postId and r.userId = :userId")
    int deleteByPostIdAndUserId(@Param("postId") Long postId, @Param("userId") Long userId);

    @Modifying
    @Query("delete from Repost r where r.postId = :postId")
    int deleteByPostId(@Param("postId") Long postId);

    @Modifying
    @Query("delete from Repost r where r.userId = :userId")
    int deleteByUserId(@Param("userId") Long userId);

    @Modifying
    @Query("delete from Repost r where r.postId in (select p.id from Post p where p.authorId = :authorId)")
    int deleteByPostAuthorId(@Param("authorId") Long authorId);
}
