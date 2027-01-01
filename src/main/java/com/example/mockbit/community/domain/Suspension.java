package com.example.mockbit.community.domain;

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

import java.time.Duration;
import java.time.Instant;

/**
 * 커뮤니티 이용 정지. 정지된 동안에는 글·댓글 쓰기, 좋아요, 리포스트, 팔로우를 할 수 없다. 거래는 그대로 할 수 있다.
 * 기록은 지우지 않고 남긴다. 해제하면 해제한 시각을 적는다.
 */
@Entity
@Getter
@Table(name = "community_suspensions", indexes = @Index(name = "idx_community_suspensions_user", columnList = "user_id, id"))
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Suspension {

    public static final int MAX_DAYS = 365;
    public static final int MAX_REASON_LENGTH = 200;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, columnDefinition = "varchar(20) not null")
    private SuspensionType type;

    /** 정지된 사용자에게 보여 줄 사유 */
    @Column(length = MAX_REASON_LENGTH)
    private String reason;

    @Column(name = "starts_at", nullable = false)
    private Instant startsAt;

    /** 정지가 끝나는 시각. 영구 정지면 null */
    @Column(name = "ends_at")
    private Instant endsAt;

    /** 이 정지의 근거가 된 신고 */
    @Column(name = "report_id")
    private Long reportId;

    /** 정지한 관리자 */
    @Column(name = "created_by", nullable = false)
    private Long createdBy;

    @Column(name = "lifted_at")
    private Instant liftedAt;

    @Column(name = "lifted_by")
    private Long liftedBy;

    private Suspension(Long userId, SuspensionType type, String reason, Instant startsAt, Instant endsAt,
                       Long reportId, Long createdBy) {
        this.userId = userId;
        this.type = type;
        this.reason = reason;
        this.startsAt = startsAt;
        this.endsAt = endsAt;
        this.reportId = reportId;
        this.createdBy = createdBy;
    }

    public static Suspension temporary(Long userId, int days, String reason, Long reportId, Long adminId, Instant now) {
        return new Suspension(userId, SuspensionType.TEMPORARY, reason, now, now.plus(Duration.ofDays(days)), reportId, adminId);
    }

    public static Suspension permanent(Long userId, String reason, Long reportId, Long adminId, Instant now) {
        return new Suspension(userId, SuspensionType.PERMANENT, reason, now, null, reportId, adminId);
    }

    public boolean isPermanent() {
        return type == SuspensionType.PERMANENT;
    }

    public boolean isActiveAt(Instant now) {
        return liftedAt == null && (endsAt == null || endsAt.isAfter(now));
    }

    public void lift(Long adminId, Instant now) {
        if (liftedAt == null) {
            this.liftedAt = now;
            this.liftedBy = adminId;
        }
    }
}
