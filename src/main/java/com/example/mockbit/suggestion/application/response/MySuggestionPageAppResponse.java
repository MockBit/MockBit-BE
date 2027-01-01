package com.example.mockbit.suggestion.application.response;

import java.util.List;

public record MySuggestionPageAppResponse(
        List<MySuggestionAppResponse> suggestions,
        String nextCursor
) {
}
