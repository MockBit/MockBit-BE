package com.example.mockbit.suggestion.application.request;

/**
 * @param category FEATURE, BUG, INCONVENIENCE, OTHER 가운데 하나
 * @param content  건의 내용. 1자 이상 1000자 이하
 */
public record SuggestionCreateAppRequest(
        String category,
        String content
) {
}
