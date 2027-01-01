package com.example.mockbit.suggestion.application.response;

import com.example.mockbit.suggestion.domain.Suggestion;
import com.example.mockbit.suggestion.domain.SuggestionCategory;

import java.util.Arrays;
import java.util.List;

/**
 * @param maxContentLength 건의 내용의 글자 수 한도
 * @param dailyLimit       한 사용자가 24시간 동안 보낼 수 있는 건의 수
 */
public record SuggestionCategoriesAppResponse(List<Item> categories, int maxContentLength, int dailyLimit) {

    public record Item(String code, String label) {
    }

    public static SuggestionCategoriesAppResponse of(int dailyLimit) {
        return new SuggestionCategoriesAppResponse(
                Arrays.stream(SuggestionCategory.values())
                        .map(category -> new Item(category.name(), category.label()))
                        .toList(),
                Suggestion.MAX_CONTENT_LENGTH,
                dailyLimit);
    }
}
