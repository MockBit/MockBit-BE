package com.example.mockbit.suggestion.application.response;

import com.example.mockbit.suggestion.domain.Suggestion;

/**
 * 보낸 사람이 보는 자기 건의.
 *
 * @param status NEW(아직 확인 전), READ(관리자가 확인함)
 * @param readAt 관리자가 확인한 시각. 확인 전이면 null
 */
public record MySuggestionAppResponse(
        Long id,
        String category,
        String categoryLabel,
        String content,
        String status,
        String createdAt,
        String readAt
) {
    public static MySuggestionAppResponse of(Suggestion suggestion) {
        return new MySuggestionAppResponse(
                suggestion.getId(),
                suggestion.getCategory().name(),
                suggestion.getCategory().label(),
                suggestion.getContent(),
                suggestion.getStatus().name(),
                suggestion.getCreatedAt() == null ? null : suggestion.getCreatedAt().toString(),
                suggestion.getReadAt() == null ? null : suggestion.getReadAt().toString());
    }
}
