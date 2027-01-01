package com.example.mockbit.community.domain;

import com.example.mockbit.common.domain.BaseEntity;
import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 글에 달린 댓글. parentId가 있으면 그 댓글에 달린 답글이다. 답글은 한 단계만 있다.
 * 좋아요 수와 답글 수는 따로 적어 두지 않고 읽을 때 센다.
 */
@Entity
@Getter
@Table(name = "comments", indexes = {
        @Index(name = "idx_comments_post", columnList = "post_id, parent_id, id"),
        @Index(name = "idx_comments_parent", columnList = "parent_id, id"),
        @Index(name = "idx_comments_author", columnList = "author_id")
})
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Comment extends BaseEntity {

    public static final int MAX_CONTENT_LENGTH = 300;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "post_id", nullable = false)
    private Long postId;

    @Column(name = "author_id", nullable = false)
    private Long authorId;

    /** 답글이면 부모 댓글의 번호. 글에 바로 단 댓글이면 null */
    @Column(name = "parent_id")
    private Long parentId;

    @Column(nullable = false, length = MAX_CONTENT_LENGTH)
    private String content;

    public Comment(Long postId, Long authorId, Long parentId, String content) {
        this.postId = postId;
        this.authorId = authorId;
        this.parentId = parentId;
        this.content = validated(content);
    }

    /**
     * 앞뒤 공백을 뺀 내용이 1자 이상 MAX_CONTENT_LENGTH자 이하여야 한다.
     */
    public static String validated(String content) {
        String trimmed = content == null ? "" : content.strip();
        if (trimmed.isEmpty()) {
            throw new MockBitException(MockbitErrorCode.COMMENT_CONTENT_EMPTY);
        }
        if (trimmed.length() > MAX_CONTENT_LENGTH) {
            throw new MockBitException(MockbitErrorCode.COMMENT_CONTENT_TOO_LONG, MAX_CONTENT_LENGTH);
        }
        return trimmed;
    }

    public boolean isWrittenBy(Long userId) {
        return authorId.equals(userId);
    }

    public boolean isReply() {
        return parentId != null;
    }
}
