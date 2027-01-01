package com.example.mockbit.suggestion.domain;

import com.example.mockbit.common.domain.BaseEntity;
import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * 사용자가 운영자에게 보내는 건의. 관리자만 읽을 수 있고, 보낸 사람은 자기가 보낸 것만 볼 수 있다.
 */
@Entity
@Getter
@Table(name = "suggestions", indexes = {
        @Index(name = "idx_suggestions_status", columnList = "status, id"),
        @Index(name = "idx_suggestions_user", columnList = "user_id, id")
})
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Suggestion extends BaseEntity {

    public static final int MAX_CONTENT_LENGTH = 1000;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 건의를 보낸 사용자 */
    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, columnDefinition = "varchar(20) not null")
    private SuggestionCategory category;

    @Column(nullable = false, length = MAX_CONTENT_LENGTH)
    private String content;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, columnDefinition = "varchar(20) not null")
    private SuggestionStatus status;

    /** 처음 읽은 관리자 */
    @Column(name = "read_by")
    private Long readBy;

    @Column(name = "read_at")
    private Instant readAt;

    public Suggestion(Long userId, SuggestionCategory category, String content) {
        this.userId = userId;
        this.category = category;
        this.content = validated(content);
        this.status = SuggestionStatus.NEW;
    }

    /**
     * 앞뒤 공백을 뺀 내용이 1자 이상 MAX_CONTENT_LENGTH자 이하여야 한다.
     */
    public static String validated(String content) {
        String trimmed = content == null ? "" : content.strip();
        if (trimmed.isEmpty()) {
            throw new MockBitException(MockbitErrorCode.SUGGESTION_CONTENT_EMPTY);
        }
        if (trimmed.length() > MAX_CONTENT_LENGTH) {
            throw new MockBitException(MockbitErrorCode.SUGGESTION_CONTENT_TOO_LONG, MAX_CONTENT_LENGTH);
        }
        return trimmed;
    }

    public boolean isNew() {
        return status == SuggestionStatus.NEW;
    }

    /**
     * 관리자가 읽었다고 적는다. 이미 읽은 건의면 처음 읽은 기록을 그대로 둔다.
     */
    public void markRead(Long adminId, Instant now) {
        if (isNew()) {
            this.status = SuggestionStatus.READ;
            this.readBy = adminId;
            this.readAt = now;
        }
    }
}
