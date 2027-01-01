package com.example.mockbit.suggestion.application;

import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.community.application.CursorPage;
import com.example.mockbit.community.application.PageQuery;
import com.example.mockbit.community.application.response.PostAuthorAppResponse;
import com.example.mockbit.suggestion.application.response.SuggestionAppResponse;
import com.example.mockbit.suggestion.application.response.SuggestionPageAppResponse;
import com.example.mockbit.suggestion.domain.Suggestion;
import com.example.mockbit.suggestion.domain.SuggestionStatus;
import com.example.mockbit.suggestion.domain.repository.SuggestionRepository;
import com.example.mockbit.user.application.UserReader;
import com.example.mockbit.user.domain.User;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 관리자가 사용자의 건의를 읽는다. 관리자만 부를 수 있다(관리자 확인은 AdminInterceptor가 한다).
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class SuggestionAdminService {

    private static final String ALL = "ALL";

    private final SuggestionRepository suggestionRepository;
    private final UserReader userReader;
    private final Clock clock;

    /**
     * @param status NEW(기본: 아직 읽지 않은 건의), READ, ALL 가운데 하나
     */
    @Transactional(readOnly = true)
    public SuggestionPageAppResponse getSuggestions(String status, PageQuery query) {
        String filter = status == null || status.isBlank()
                ? SuggestionStatus.NEW.name() : status.strip().toUpperCase(Locale.ROOT);
        List<Suggestion> rows = ALL.equals(filter)
                ? suggestionRepository.findLatest(query.beforeId(), query.limitWithLookahead())
                : suggestionRepository.findLatestByStatus(
                        parseStatus(filter), query.beforeId(), query.limitWithLookahead());
        CursorPage<Suggestion> page = CursorPage.of(rows, query.size(), Suggestion::getId);
        return new SuggestionPageAppResponse(
                assemble(page.items()), page.nextCursor(), suggestionRepository.countByStatus(SuggestionStatus.NEW));
    }

    @Transactional(readOnly = true)
    public SuggestionAppResponse getSuggestion(Long suggestionId) {
        return assemble(List.of(find(suggestionId))).get(0);
    }

    /**
     * 건의를 읽었다고 적는다. 이미 읽은 건의여도 성공으로 답하고, 처음 읽은 기록은 바꾸지 않는다.
     */
    @Transactional
    public SuggestionAppResponse markRead(Long adminId, Long suggestionId) {
        Suggestion suggestion = find(suggestionId);
        if (suggestion.isNew()) {
            suggestion.markRead(adminId, clock.instant());
            suggestionRepository.flush();
            log.info("건의를 읽었습니다. - Admin: {}, Suggestion: {}", adminId, suggestionId);
        }
        return assemble(List.of(suggestion)).get(0);
    }

    private Suggestion find(Long suggestionId) {
        return suggestionRepository.findById(suggestionId)
                .orElseThrow(() -> new MockBitException(MockbitErrorCode.SUGGESTION_NOT_FOUND));
    }

    /**
     * 건의에 보낸 사람과 읽은 관리자를 붙인다. 여러 건이어도 사용자는 한 번에 읽는다.
     */
    private List<SuggestionAppResponse> assemble(List<Suggestion> suggestions) {
        if (suggestions.isEmpty()) {
            return List.of();
        }
        Set<Long> userIds = new HashSet<>();
        suggestions.forEach(suggestion -> {
            userIds.add(suggestion.getUserId());
            if (suggestion.getReadBy() != null) {
                userIds.add(suggestion.getReadBy());
            }
        });
        Map<Long, User> users = userReader.findAllByIds(userIds);
        return suggestions.stream()
                .map(suggestion -> SuggestionAppResponse.of(
                        suggestion, person(users, suggestion.getUserId()), person(users, suggestion.getReadBy())))
                .toList();
    }

    /**
     * 탈퇴해서 없는 사용자면 null
     */
    private PostAuthorAppResponse person(Map<Long, User> users, Long userId) {
        User user = userId == null ? null : users.get(userId);
        return user == null ? null : PostAuthorAppResponse.of(user);
    }

    private SuggestionStatus parseStatus(String value) {
        try {
            return SuggestionStatus.valueOf(value);
        } catch (IllegalArgumentException e) {
            throw new MockBitException(MockbitErrorCode.INVALID_FEED_CONDITION);
        }
    }
}
