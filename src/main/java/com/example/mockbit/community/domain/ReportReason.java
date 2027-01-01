package com.example.mockbit.community.domain;

/**
 * 신고 사유. 사유를 더하려면 여기에 한 줄을 더하면 화면의 목록에도 나타난다.
 */
public enum ReportReason {
    SPAM("스팸·광고"),
    ABUSE("욕설·비방"),
    SEXUAL("음란·선정성"),
    FRAUD("사기·허위 정보"),
    OTHER("기타");

    private final String label;

    ReportReason(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
