package com.example.mockbit.community.domain.repository;

import com.example.mockbit.community.domain.PostImage;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface PostImageRepository extends JpaRepository<PostImage, Long> {

    /** 여러 글의 사진을 글마다 붙인 순서대로 읽는다. */
    @Query("select i from PostImage i where i.postId in :postIds order by i.postId, i.sortOrder")
    List<PostImage> findByPostIds(@Param("postIds") Collection<Long> postIds);

    @Query("select i.fileName from PostImage i where i.postId = :postId")
    List<String> findFileNamesByPostId(@Param("postId") Long postId);

    @Modifying
    @Query("delete from PostImage i where i.postId = :postId")
    int deleteByPostId(@Param("postId") Long postId);

    /* 회원 탈퇴 */

    @Query("select i.fileName from PostImage i where i.postId in (select p.id from Post p where p.authorId = :authorId)")
    List<String> findFileNamesByPostAuthorId(@Param("authorId") Long authorId);

    @Modifying
    @Query("delete from PostImage i where i.postId in (select p.id from Post p where p.authorId = :authorId)")
    int deleteByPostAuthorId(@Param("authorId") Long authorId);
}
