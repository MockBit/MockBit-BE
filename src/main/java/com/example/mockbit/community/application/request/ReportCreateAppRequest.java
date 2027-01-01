package com.example.mockbit.community.application.request;

/**
 * @param targetType POST, COMMENT, USER 가운데 하나
 * @param targetId   신고할 글·댓글·사용자의 번호
 * @param reason     신고 사유 코드
 * @param detail     자세한 내용. 없어도 된다.
 */
public record ReportCreateAppRequest(
        String targetType,
        Long targetId,
        String reason,
        String detail
) {
}
