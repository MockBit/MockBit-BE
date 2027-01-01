package com.example.mockbit.community.domain.repository;

import com.example.mockbit.community.domain.PostLike;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface PostLikeRepository extends JpaRepository<PostLike, Long> {

    boolean existsByPostIdAndUserId(Long postId, Long userId);

    /** 주어진 글 가운데 이 사용자가 좋아요를 누른 글의 번호 */
    @Query("select l.postId from PostLike l where l.userId = :userId and l.postId in :postIds")
    List<Long> findLikedPostIds(@Param("userId") Long userId, @Param("postIds") Collection<Long> postIds);

    @Modifying
    @Query("delete from PostLike l where l.postId = :postId and l.userId = :userId")
    int deleteByPostIdAndUserId(@Param("postId") Long postId, @Param("userId") Long userId);

    @Modifying
    @Query("delete from PostLike l where l.postId = :postId")
    int deleteByPostId(@Param("postId") Long postId);

    @Modifying
    @Query("delete from PostLike l where l.userId = :userId")
    int deleteByUserId(@Param("userId") Long userId);

    @Modifying
    @Query("delete from PostLike l where l.postId in (select p.id from Post p where p.authorId = :authorId)")
    int deleteByPostAuthorId(@Param("authorId") Long authorId);
}
