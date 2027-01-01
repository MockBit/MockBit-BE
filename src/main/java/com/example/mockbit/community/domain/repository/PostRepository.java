package com.example.mockbit.community.domain.repository;

import java.time.Instant;
import com.example.mockbit.community.domain.Post;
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

public interface PostRepository extends JpaRepository<Post, Long> {

    /** 좋아요·리포스트 수를 바꾸거나 글을 지우기 전에 글 행을 잠그고 읽는다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Post p where p.id = :id")
    Optional<Post> findByIdForUpdate(@Param("id") Long id);

    /* 최신순 목록. 글 번호가 beforeId보다 작은 글을 큰 번호부터 읽는다. */

    @Query("select p from Post p where p.id < :beforeId order by p.id desc")
    List<Post> findLatest(@Param("beforeId") long beforeId, Pageable pageable);

    @Query("select p from Post p where p.authorId = :authorId and p.id < :beforeId order by p.id desc")
    List<Post> findLatestByAuthor(@Param("authorId") Long authorId, @Param("beforeId") long beforeId, Pageable pageable);

    @Query("""
            select p from Post p
            where p.id < :beforeId
              and p.authorId in (select f.followeeId from Follow f where f.followerId = :followerId)
            order by p.id desc
            """)
    List<Post> findLatestOfFollowees(@Param("followerId") Long followerId, @Param("beforeId") long beforeId, Pageable pageable);

    long countByAuthorId(Long authorId);

    @Query("select p.id from Post p where p.authorId = :authorId")
    List<Long> findIdsByAuthorId(@Param("authorId") Long authorId);

    /** 여러 글의 행을 번호가 작은 것부터 잠근다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Post p where p.id in :ids order by p.id")
    List<Post> findAllByIdForUpdate(@Param("ids") Collection<Long> ids);

    /* 회원 탈퇴 */

    @Modifying
    @Query("""
            update Post p set p.likeCount = p.likeCount - 1
            where p.likeCount > 0 and p.id in (select l.postId from PostLike l where l.userId = :userId)
            """)
    int decreaseLikeCountsOfPostsLikedBy(@Param("userId") Long userId);

    @Modifying
    @Query("""
            update Post p set p.repostCount = p.repostCount - 1
            where p.repostCount > 0 and p.id in (select r.postId from Repost r where r.userId = :userId)
            """)
    int decreaseRepostCountsOfPostsRepostedBy(@Param("userId") Long userId);

    @Modifying
    @Query("delete from Post p where p.authorId = :authorId")
    int deleteByAuthorId(@Param("authorId") Long authorId);

    /** 이용 통계: 이 시각 이후에 만들어진 것들의 만든 시각 */
    @Query("select e.createdAt from Post e where e.createdAt >= :from")
    List<Instant> findCreatedAtSince(@Param("from") Instant from);
}
