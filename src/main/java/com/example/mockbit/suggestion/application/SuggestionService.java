package com.example.mockbit.suggestion.application;

import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.community.application.CursorPage;
import com.example.mockbit.community.application.PageQuery;
import com.example.mockbit.suggestion.application.request.SuggestionCreateAppRequest;
import com.example.mockbit.suggestion.application.response.MySuggestionAppResponse;
import com.example.mockbit.suggestion.application.response.MySuggestionPageAppResponse;
import com.example.mockbit.suggestion.application.response.SuggestionCategoriesAppResponse;
import com.example.mockbit.suggestion.application.response.SuggestionCreatedAppResponse;
import com.example.mockbit.suggestion.domain.Suggestion;
import com.example.mockbit.suggestion.domain.SuggestionCategory;
import com.example.mockbit.suggestion.domain.repository.SuggestionRepository;
import com.example.mockbit.user.application.UserReader;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;

/**
 * 건의 보내기와 본인이 보낸 건의 보기. 로그인한 사용자만 쓸 수 있다.
 * 건의를 읽는 일은 SuggestionAdminService가 한다.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class SuggestionService {

    /** 한 사용자가 24시간 동안 보낼 수 있는 건의 수 */
    public static final int DAILY_LIMIT = 10;
    private static final Duration LIMIT_WINDOW = Duration.ofDays(1);

    private final SuggestionRepository suggestionRepository;
    private final UserReader userReader;
    private final Clock clock;

    public SuggestionCategoriesAppResponse getCategories() {
        return SuggestionCategoriesAppResponse.of(DAILY_LIMIT);
    }

    /**
     * 건의를 보낸다. 같은 사용자가 동시에 여러 번 보내도 하루 한도를 넘지 않게 사용자 행을 잠그고 센다.
     */
    @Transactional
    public SuggestionCreatedAppResponse submit(Long userId, SuggestionCreateAppRequest request) {
        SuggestionCategory category = parseCategory(request.category());
        String content = Suggestion.validated(request.content());

        userReader.getMemberForUpdate(userId);
        Instant since = clock.instant().minus(LIMIT_WINDOW);
        if (suggestionRepository.countByUserIdSince(userId, since) >= DAILY_LIMIT) {
            throw new MockBitException(MockbitErrorCode.SUGGESTION_LIMIT_EXCEEDED, DAILY_LIMIT);
        }

        Suggestion suggestion = suggestionRepository.save(new Suggestion(userId, category, content));
        log.info("건의를 접수했습니다. - User: {}, Suggestion: {}, Category: {}", userId, suggestion.getId(), category);
        return new SuggestionCreatedAppResponse(suggestion.getId());
    }

    /**
     * 본인이 보낸 건의. 최근에 보낸 것부터 보여 준다.
     */
    @Transactional(readOnly = true)
    public MySuggestionPageAppResponse getMine(Long userId, PageQuery query) {
        userReader.getMember(userId);
        CursorPage<Suggestion> page = CursorPage.of(
                suggestionRepository.findLatestByUserId(userId, query.beforeId(), query.limitWithLookahead()),
                query.size(), Suggestion::getId);
        return new MySuggestionPageAppResponse(
                page.items().stream().map(MySuggestionAppResponse::of).toList(), page.nextCursor());
    }

    /**
     * 회원 탈퇴 때 그 사용자가 보낸 건의를 모두 지운다. 부르는 쪽이 먼저 사용자 행을 잠가 두어야 한다.
     */
    @Transactional
    public void removeAllOf(Long userId) {
        int removed = suggestionRepository.deleteByUserId(userId);
        if (removed > 0) {
            log.info("탈퇴하는 사용자의 건의를 지웠습니다. - User: {}, 건의: {}건", userId, removed);
        }
    }

    private SuggestionCategory parseCategory(String value) {
        if (value == null || value.isBlank()) {
            throw new MockBitException(MockbitErrorCode.INVALID_SUGGESTION);
        }
        try {
            return SuggestionCategory.valueOf(value.strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new MockBitException(MockbitErrorCode.INVALID_SUGGESTION);
        }
    }
}
