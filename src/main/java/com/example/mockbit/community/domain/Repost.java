package com.example.mockbit.community.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * 한 사용자가 한 글을 리포스트한 기록. 같은 글은 한 번만 리포스트할 수 있다.
 */
@Entity
@Getter
@Table(
        name = "reposts",
        uniqueConstraints = @UniqueConstraint(name = "uk_reposts_post_user", columnNames = {"post_id", "user_id"}),
        indexes = @Index(name = "idx_reposts_user", columnList = "user_id, id")
)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Repost {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "post_id", nullable = false)
    private Long postId;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    public Repost(Long postId, Long userId) {
        this.postId = postId;
        this.userId = userId;
        this.createdAt = Instant.now();
    }
}
