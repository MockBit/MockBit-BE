package com.example.mockbit.suggestion.domain;

/**
 * 건의의 종류. 종류를 더하려면 여기에 한 줄을 더하면 화면의 목록에도 나타난다.
 */
public enum SuggestionCategory {
    FEATURE("기능 제안"),
    BUG("오류 제보"),
    INCONVENIENCE("불편 사항"),
    OTHER("기타");

    private final String label;

    SuggestionCategory(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
