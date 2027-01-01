package com.example.mockbit.community.domain.repository;

import java.time.Instant;
import com.example.mockbit.community.domain.Comment;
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

public interface CommentRepository extends JpaRepository<Comment, Long> {

    /** 글 행을 잠근 뒤, 댓글이 아직 있는지 최신 값으로 확인할 때 쓴다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Comment c where c.id = :id")
    Optional<Comment> findByIdForUpdate(@Param("id") Long id);

    /* 등록순 목록. 댓글 번호가 afterId보다 큰 댓글을 작은 번호부터 읽는다. */

    @Query("select c from Comment c where c.postId = :postId and c.parentId is null and c.id > :afterId order by c.id asc")
    List<Comment> findTopLevel(@Param("postId") Long postId, @Param("afterId") long afterId, Pageable pageable);

    @Query("select c from Comment c where c.parentId = :parentId and c.id > :afterId order by c.id asc")
    List<Comment> findReplies(@Param("parentId") Long parentId, @Param("afterId") long afterId, Pageable pageable);

    /* 세기. 결과의 한 줄은 [번호, 개수] */

    @Query("select c.postId, count(c) from Comment c where c.postId in :postIds group by c.postId")
    List<Object[]> countByPostIds(@Param("postIds") Collection<Long> postIds);

    @Query("select c.parentId, count(c) from Comment c where c.parentId in :parentIds group by c.parentId")
    List<Object[]> countRepliesByParentIds(@Param("parentIds") Collection<Long> parentIds);

    /* 지우기 */

    /** 댓글 하나와 거기에 달린 답글 */
    @Modifying
    @Query("delete from Comment c where c.id = :id or c.parentId = :id")
    int deleteWithReplies(@Param("id") Long id);

    @Modifying
    @Query("delete from Comment c where c.postId = :postId")
    int deleteByPostId(@Param("postId") Long postId);

    /* 회원 탈퇴 */

    @Query("select distinct c.postId from Comment c where c.authorId = :authorId")
    List<Long> findPostIdsByAuthorId(@Param("authorId") Long authorId);

    @Query("select c.id from Comment c where c.authorId = :authorId")
    List<Long> findIdsByAuthorId(@Param("authorId") Long authorId);

    @Modifying
    @Query("delete from Comment c where c.parentId in :parentIds")
    int deleteRepliesOf(@Param("parentIds") Collection<Long> parentIds);

    @Modifying
    @Query("delete from Comment c where c.authorId = :authorId")
    int deleteByAuthorId(@Param("authorId") Long authorId);

    @Modifying
    @Query("delete from Comment c where c.postId in (select p.id from Post p where p.authorId = :authorId)")
    int deleteByPostAuthorId(@Param("authorId") Long authorId);

    /** 이용 통계: 이 시각 이후에 만들어진 것들의 만든 시각 */
    @Query("select e.createdAt from Comment e where e.createdAt >= :from")
    List<Instant> findCreatedAtSince(@Param("from") Instant from);
}
