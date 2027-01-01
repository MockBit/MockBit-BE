package com.example.mockbit.suggestion.application.response;

import com.example.mockbit.community.application.response.PostAuthorAppResponse;
import com.example.mockbit.suggestion.domain.Suggestion;

/**
 * 관리자 화면에 보이는 건의.
 *
 * @param author 건의를 보낸 사용자. 찾을 수 없으면 null
 * @param readAt 관리자가 처음 읽은 시각. 아직 읽지 않았으면 null
 * @param readBy 처음 읽은 관리자. 아직 읽지 않았거나 그 관리자가 탈퇴했으면 null
 */
public record SuggestionAppResponse(
        Long id,
        String category,
        String categoryLabel,
        String content,
        String status,
        String createdAt,
        PostAuthorAppResponse author,
        String readAt,
        PostAuthorAppResponse readBy
) {
    public static SuggestionAppResponse of(Suggestion suggestion, PostAuthorAppResponse author, PostAuthorAppResponse readBy) {
        return new SuggestionAppResponse(
                suggestion.getId(),
                suggestion.getCategory().name(),
                suggestion.getCategory().label(),
                suggestion.getContent(),
                suggestion.getStatus().name(),
                suggestion.getCreatedAt() == null ? null : suggestion.getCreatedAt().toString(),
                author,
                suggestion.getReadAt() == null ? null : suggestion.getReadAt().toString(),
                readBy);
    }
}
