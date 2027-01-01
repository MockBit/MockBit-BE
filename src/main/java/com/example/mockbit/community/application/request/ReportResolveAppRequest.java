package com.example.mockbit.community.application.request;

/**
 * @param decision      DISMISS, DELETE_CONTENT, SUSPEND_TEMPORARY, SUSPEND_PERMANENT 가운데 하나
 * @param days          일시 정지 기간(일). SUSPEND_TEMPORARY일 때만 쓴다.
 * @param deleteContent 정지하면서 신고된 글·댓글도 지울지
 * @param reason        정지된 사용자에게 보여 줄 사유
 * @param note          관리자만 보는 메모
 */
public record ReportResolveAppRequest(
        String decision,
        Integer days,
        Boolean deleteContent,
        String reason,
        String note
) {
}
