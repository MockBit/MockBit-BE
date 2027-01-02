package com.example.mockbit.community.application.response;

import com.example.mockbit.community.domain.Report;

import java.util.List;

/**
 * 관리자 화면에 보이는 신고.
 *
 * @param postId                신고된 글, 또는 신고된 댓글이 달린 글. 사용자 신고면 null
 * @param contentSnapshot       신고 당시의 글·댓글 내용. 사용자 신고면 null, 사진만 있는 글이면 빈 문자열
 * @param images                신고된 글에 지금 붙어 있는 사진. 댓글·사용자 신고이거나 글이 지워졌으면 빈 목록
 * @param targetExists          신고된 글·댓글·사용자가 아직 있는지
 * @param reporter              신고한 사용자. 탈퇴했으면 null
 * @param targetUser            신고된 글·댓글을 쓴 사용자, 또는 신고된 사용자. 탈퇴했으면 null
 * @param targetUserReportCount 그 사용자가 지금까지 받은 신고 수
 * @param targetUserSuspension  그 사용자에게 지금 효력이 있는 정지. 없으면 null
 * @param suspensionHistory     그 사용자의 정지 기록(최신순). 한 건을 자세히 볼 때만 채우고 목록에서는 null
 */
public record ReportAppResponse(
        Long id,
        String status,
        String targetType,
        Long targetId,
        Long postId,
        String reason,
        String reasonLabel,
        String detail,
        String contentSnapshot,
        List<PostImageAppResponse> images,
        boolean targetExists,
        String createdAt,
        PostAuthorAppResponse reporter,
        PostAuthorAppResponse targetUser,
        long targetUserReportCount,
        SuspensionAppResponse targetUserSuspension,
        String decision,
        String handledAt,
        PostAuthorAppResponse handledBy,
        String note,
        List<SuspensionAppResponse> suspensionHistory
) {
    public static ReportAppResponse of(
            Report report, List<PostImageAppResponse> images, boolean targetExists,
            PostAuthorAppResponse reporter, PostAuthorAppResponse targetUser,
            long targetUserReportCount, SuspensionAppResponse targetUserSuspension, PostAuthorAppResponse handledBy,
            List<SuspensionAppResponse> suspensionHistory
    ) {
        return new ReportAppResponse(
                report.getId(),
                report.getStatus().name(),
                report.getTargetType().name(),
                report.getTargetId(),
                report.getPostId(),
                report.getReason().name(),
                report.getReason().label(),
                report.getDetail(),
                report.getContentSnapshot(),
                images,
                targetExists,
                report.getCreatedAt() == null ? null : report.getCreatedAt().toString(),
                reporter,
                targetUser,
                targetUserReportCount,
                targetUserSuspension,
                report.getDecision() == null ? null : report.getDecision().name(),
                report.getHandledAt() == null ? null : report.getHandledAt().toString(),
                handledBy,
                report.getNote(),
                suspensionHistory);
    }
}
