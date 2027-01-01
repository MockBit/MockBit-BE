package com.example.mockbit.suggestion;

import com.example.mockbit.suggestion.domain.Suggestion;
import com.example.mockbit.suggestion.domain.SuggestionCategory;
import com.example.mockbit.user.domain.User;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;

/**
 * 건의 테스트가 함께 쓰는 준비물.
 */
final class SuggestionFixtures {

    static final Instant SENT_AT = Instant.parse("2027-01-01T03:00:00Z");

    private SuggestionFixtures() {
    }

    static User user(long id, String nickname) {
        User user = User.createUser("user%04d".formatted(id), "Password1!", nickname);
        ReflectionTestUtils.setField(user, "id", id);
        return user;
    }

    /**
     * 번호와 보낸 시각이 붙은, 아직 읽지 않은 건의
     */
    static Suggestion suggestion(long id, long userId, SuggestionCategory category, String content) {
        Suggestion suggestion = new Suggestion(userId, category, content);
        ReflectionTestUtils.setField(suggestion, "id", id);
        ReflectionTestUtils.setField(suggestion, "createdAt", SENT_AT);
        return suggestion;
    }

    static Suggestion readSuggestion(long id, long userId, long adminId, Instant readAt) {
        Suggestion suggestion = suggestion(id, userId, SuggestionCategory.FEATURE, "읽은 건의 " + id);
        suggestion.markRead(adminId, readAt);
        return suggestion;
    }
}
