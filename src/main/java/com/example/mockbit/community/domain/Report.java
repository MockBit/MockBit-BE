package com.example.mockbit.community.domain;

import com.example.mockbit.common.domain.BaseEntity;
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
 * 커뮤니티 신고. 글·댓글·사용자를 신고할 수 있고, 관리자가 검토해 닫는다.
 * 신고된 글·댓글이 나중에 지워져도 검토할 수 있게 신고 당시의 내용을 함께 적어 둔다.
 */
@Entity
@Getter
@Table(name = "community_reports", indexes = {
        @Index(name = "idx_community_reports_status", columnList = "status, id"),
        @Index(name = "idx_community_reports_target_user", columnList = "target_user_id"),
        @Index(name = "idx_community_reports_target", columnList = "target_type, target_id, status"),
        @Index(name = "idx_community_reports_reporter", columnList = "reporter_id")
})
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Report extends BaseEntity {

    public static final int MAX_DETAIL_LENGTH = 300;
    public static final int MAX_NOTE_LENGTH = 300;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "reporter_id", nullable = false)
    private Long reporterId;

    @Enumerated(EnumType.STRING)
    @Column(name = "target_type", nullable = false, columnDefinition = "varchar(20) not null")
    private ReportTargetType targetType;

    /** 신고된 글·댓글·사용자의 번호 */
    @Column(name = "target_id", nullable = false)
    private Long targetId;

    /** 신고된 글·댓글을 쓴 사용자, 또는 신고된 사용자 */
    @Column(name = "target_user_id", nullable = false)
    private Long targetUserId;

    /** 신고된 글, 또는 신고된 댓글이 달린 글. 사용자 신고면 null */
    @Column(name = "post_id")
    private Long postId;

    /** 신고 당시의 글·댓글 내용. 사용자 신고면 null */
    @Column(name = "content_snapshot", length = Post.MAX_CONTENT_LENGTH)
    private String contentSnapshot;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, columnDefinition = "varchar(20) not null")
    private ReportReason reason;

    @Column(length = MAX_DETAIL_LENGTH)
    private String detail;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, columnDefinition = "varchar(20) not null")
    private ReportStatus status;

    @Enumerated(EnumType.STRING)
    @Column(columnDefinition = "varchar(30)")
    private ReportDecision decision;

    /** 관리자만 보는 메모 */
    @Column(length = MAX_NOTE_LENGTH)
    private String note;

    /** 이 신고로 만든 정지 */
    @Column(name = "suspension_id")
    private Long suspensionId;

    @Column(name = "handled_by")
    private Long handledBy;

    @Column(name = "handled_at")
    private Instant handledAt;

    private Report(Long reporterId, ReportTargetType targetType, Long targetId, Long targetUserId, Long postId,
                   String contentSnapshot, ReportReason reason, String detail) {
        this.reporterId = reporterId;
        this.targetType = targetType;
        this.targetId = targetId;
        this.targetUserId = targetUserId;
        this.postId = postId;
        this.contentSnapshot = contentSnapshot;
        this.reason = reason;
        this.detail = detail;
        this.status = ReportStatus.PENDING;
    }

    public static Report ofPost(Long reporterId, Post post, ReportReason reason, String detail) {
        return new Report(reporterId, ReportTargetType.POST, post.getId(), post.getAuthorId(), post.getId(),
                post.getContent(), reason, detail);
    }

    public static Report ofComment(Long reporterId, Comment comment, ReportReason reason, String detail) {
        return new Report(reporterId, ReportTargetType.COMMENT, comment.getId(), comment.getAuthorId(), comment.getPostId(),
                comment.getContent(), reason, detail);
    }

    public static Report ofUser(Long reporterId, Long targetUserId, ReportReason reason, String detail) {
        return new Report(reporterId, ReportTargetType.USER, targetUserId, targetUserId, null, null, reason, detail);
    }

    public boolean isPending() {
        return status == ReportStatus.PENDING;
    }

    /**
     * 검토를 끝낸다. 기각이면 DISMISSED, 그 밖의 결정이면 RESOLVED가 된다.
     */
    public void handle(ReportDecision decision, Long adminId, String note, Long suspensionId, Instant now) {
        this.status = decision == ReportDecision.DISMISS ? ReportStatus.DISMISSED : ReportStatus.RESOLVED;
        this.decision = decision;
        this.handledBy = adminId;
        this.note = note;
        this.suspensionId = suspensionId;
        this.handledAt = now;
    }
}
