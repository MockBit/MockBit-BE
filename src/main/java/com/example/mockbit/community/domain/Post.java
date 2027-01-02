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
 * 커뮤니티 글.
 * 좋아요·리포스트 수는 글에 함께 적어 둔다. 목록을 그릴 때마다 세지 않아도 되고, 나중에 인기순 정렬에도 쓸 수 있다.
 */
@Entity
@Getter
@Table(name = "posts", indexes = @Index(name = "idx_posts_author", columnList = "author_id, id"))
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Post extends BaseEntity {

    public static final int MAX_CONTENT_LENGTH = 500;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "author_id", nullable = false)
    private Long authorId;

    @Column(nullable = false, length = MAX_CONTENT_LENGTH)
    private String content;

    @Column(name = "like_count", nullable = false)
    private long likeCount;

    @Column(name = "repost_count", nullable = false)
    private long repostCount;

    public Post(Long authorId, String content) {
        this(authorId, content, false);
    }

    /**
     * @param hasImages 사진이 붙는 글인지. 사진이 있으면 내용은 비어 있어도 된다.
     */
    public Post(Long authorId, String content, boolean hasImages) {
        this.authorId = authorId;
        this.content = normalized(content, hasImages);
    }

    /**
     * 앞뒤 공백을 뺀 내용을 돌려준다. MAX_CONTENT_LENGTH자 이하여야 하고, 사진이 없는 글은 1자 이상이어야 한다.
     * 사진만 있는 글의 내용은 빈 문자열이다.
     */
    public static String normalized(String content, boolean hasImages) {
        String trimmed = content == null ? "" : content.strip();
        if (trimmed.isEmpty() && !hasImages) {
            throw new MockBitException(MockbitErrorCode.POST_CONTENT_EMPTY);
        }
        if (trimmed.length() > MAX_CONTENT_LENGTH) {
            throw new MockBitException(MockbitErrorCode.POST_CONTENT_TOO_LONG, MAX_CONTENT_LENGTH);
        }
        return trimmed;
    }

    public boolean isWrittenBy(Long userId) {
        return authorId.equals(userId);
    }

    public void increaseLikeCount() {
        likeCount++;
    }

    public void decreaseLikeCount() {
        likeCount = Math.max(0, likeCount - 1);
    }

    public void increaseRepostCount() {
        repostCount++;
    }

    public void decreaseRepostCount() {
        repostCount = Math.max(0, repostCount - 1);
    }
}
