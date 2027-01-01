package com.example.mockbit.community.domain;

public enum ReportStatus {
    /** 관리자 검토를 기다리는 중 */
    PENDING,
    /** 글·댓글 삭제나 정지 같은 조치를 했다 */
    RESOLVED,
    /** 문제없다고 보고 조치 없이 닫았다 */
    DISMISSED
}
