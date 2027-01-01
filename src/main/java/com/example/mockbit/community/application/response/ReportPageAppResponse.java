package com.example.mockbit.community.application.response;

import java.util.List;

/**
 * @param pendingCount 검토를 기다리는 신고의 전체 수
 */
public record ReportPageAppResponse(
        List<ReportAppResponse> reports,
        String nextCursor,
        long pendingCount
) {
}
