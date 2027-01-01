package com.example.mockbit.community.domain;

/**
 * 신고 대상의 종류. 글과 댓글은 그것을 쓴 사용자가, 사용자 신고는 그 사용자가 검토 대상이 된다.
 */
public enum ReportTargetType {
    POST,
    COMMENT,
    USER
}
