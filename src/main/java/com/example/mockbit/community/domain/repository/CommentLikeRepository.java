package com.example.mockbit.community.domain.repository;

import com.example.mockbit.community.domain.CommentLike;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface CommentLikeRepository extends JpaRepository<CommentLike, Long> {

    boolean existsByCommentIdAndUserId(Long commentId, Long userId);

    long countByCommentId(Long commentId);

    /** 결과의 한 줄은 [댓글 번호, 좋아요 수] */
    @Query("select l.commentId, count(l) from CommentLike l where l.commentId in :commentIds group by l.commentId")
    List<Object[]> countByCommentIds(@Param("commentIds") Collection<Long> commentIds);

    /** 주어진 댓글 가운데 이 사용자가 좋아요를 누른 댓글의 번호 */
    @Query("select l.commentId from CommentLike l where l.userId = :userId and l.commentId in :commentIds")
    List<Long> findLikedCommentIds(@Param("userId") Long userId, @Param("commentIds") Collection<Long> commentIds);

    @Modifying
    @Query("delete from CommentLike l where l.commentId = :commentId and l.userId = :userId")
    int deleteByCommentIdAndUserId(@Param("commentId") Long commentId, @Param("userId") Long userId);

    /** 댓글 하나와 거기에 달린 답글의 좋아요 */
    @Modifying
    @Query("""
            delete from CommentLike l
            where l.commentId = :commentId
               or l.commentId in (select c.id from Comment c where c.parentId = :commentId)
            """)
    int deleteOfCommentWithReplies(@Param("commentId") Long commentId);

    @Modifying
    @Query("delete from CommentLike l where l.commentId in (select c.id from Comment c where c.postId = :postId)")
    int deleteByPostId(@Param("postId") Long postId);

    /* 회원 탈퇴 */

    @Modifying
    @Query("delete from CommentLike l where l.userId = :userId")
    int deleteByUserId(@Param("userId") Long userId);

    @Modifying
    @Query("delete from CommentLike l where l.commentId in :commentIds")
    int deleteByCommentIds(@Param("commentIds") Collection<Long> commentIds);

    @Modifying
    @Query("delete from CommentLike l where l.commentId in (select c.id from Comment c where c.parentId in :parentIds)")
    int deleteOfRepliesOf(@Param("parentIds") Collection<Long> parentIds);

    @Modifying
    @Query("""
            delete from CommentLike l
            where l.commentId in (
                select c.id from Comment c where c.postId in (select p.id from Post p where p.authorId = :authorId))
            """)
    int deleteByPostAuthorId(@Param("authorId") Long authorId);
}
