package com.example.mockbit.community.domain;

/**
 * 관리자가 신고를 검토하고 내리는 결정.
 */
public enum ReportDecision {
    /** 조치 없이 닫는다 */
    DISMISS,
    /** 신고된 글·댓글만 지운다 */
    DELETE_CONTENT,
    /** 기간을 정해 커뮤니티 이용을 정지한다 */
    SUSPEND_TEMPORARY,
    /** 커뮤니티 이용을 영구 정지한다 */
    SUSPEND_PERMANENT;

    public boolean isSuspension() {
        return this == SUSPEND_TEMPORARY || this == SUSPEND_PERMANENT;
    }
}
