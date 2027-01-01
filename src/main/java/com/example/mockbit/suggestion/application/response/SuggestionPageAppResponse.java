package com.example.mockbit.suggestion.application.response;

import java.util.List;

/**
 * @param newCount 관리자가 아직 읽지 않은 건의의 전체 수
 */
public record SuggestionPageAppResponse(
        List<SuggestionAppResponse> suggestions,
        String nextCursor,
        long newCount
) {
}
