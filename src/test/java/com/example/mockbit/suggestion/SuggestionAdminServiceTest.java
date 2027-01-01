package com.example.mockbit.suggestion;

import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.community.application.PageQuery;
import com.example.mockbit.suggestion.application.SuggestionAdminService;
import com.example.mockbit.suggestion.application.response.SuggestionAppResponse;
import com.example.mockbit.suggestion.application.response.SuggestionPageAppResponse;
import com.example.mockbit.suggestion.domain.Suggestion;
import com.example.mockbit.suggestion.domain.SuggestionCategory;
import com.example.mockbit.suggestion.domain.SuggestionStatus;
import com.example.mockbit.suggestion.domain.repository.SuggestionRepository;
import com.example.mockbit.support.MutableClock;
import com.example.mockbit.user.application.UserReader;
import com.example.mockbit.user.domain.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageRequest;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import static com.example.mockbit.suggestion.SuggestionFixtures.readSuggestion;
import static com.example.mockbit.suggestion.SuggestionFixtures.suggestion;
import static com.example.mockbit.suggestion.SuggestionFixtures.user;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SuggestionAdminServiceTest {

    private static final Long ADMIN_ID = 99L;
    private static final Long OTHER_ADMIN_ID = 98L;
    private static final Long WRITER_ID = 1L;
    private static final Long GONE_ID = 404L;
    private static final Instant NOW = Instant.parse("2027-01-02T03:00:00Z");
    private static final Instant READ_AT = Instant.parse("2027-01-01T09:00:00Z");

    private SuggestionRepository suggestionRepository;
    private UserReader userReader;
    private SuggestionAdminService service;

    @BeforeEach
    void setUp() {
        suggestionRepository = mock(SuggestionRepository.class);
        userReader = mock(UserReader.class);
        service = new SuggestionAdminService(suggestionRepository, userReader, new MutableClock(NOW));

        // 있는 사용자만 돌려준다. 탈퇴한 사용자(GONE_ID)는 빠진다.
        Map<Long, User> users = Map.of(
                WRITER_ID, user(WRITER_ID, "건의왕"),
                ADMIN_ID, user(ADMIN_ID, "관리자"),
                OTHER_ADMIN_ID, user(OTHER_ADMIN_ID, "부관리자"));
        when(userReader.findAllByIds(anyCollection())).thenAnswer(invocation -> {
            Collection<Long> ids = invocation.getArgument(0);
            return ids.stream().filter(users::containsKey).collect(Collectors.toMap(id -> id, users::get));
        });
        when(suggestionRepository.countByStatus(SuggestionStatus.NEW)).thenReturn(4L);
    }

    @Test
    void 상태를_주지_않으면_읽지_않은_건의만_최근_것부터_보여_준다() {
        when(suggestionRepository.findLatestByStatus(SuggestionStatus.NEW, Long.MAX_VALUE, PageRequest.of(0, 21)))
                .thenReturn(List.of(
                        suggestion(7, WRITER_ID, SuggestionCategory.BUG, "차트가 멈춰요"),
                        suggestion(5, WRITER_ID, SuggestionCategory.FEATURE, "알림 기능")));

        for (String status : new String[]{null, "", "  "}) {
            SuggestionPageAppResponse page = service.getSuggestions(status, PageQuery.of(null, null));

            assertThat(page.suggestions()).extracting(SuggestionAppResponse::id).containsExactly(7L, 5L);
            assertThat(page.nextCursor()).isNull();
            assertThat(page.newCount()).isEqualTo(4);
        }
    }

    @Test
    void 건의에는_보낸_사람과_읽은_관리자가_붙는다() {
        when(suggestionRepository.findLatest(Long.MAX_VALUE, PageRequest.of(0, 21)))
                .thenReturn(List.of(
                        suggestion(7, WRITER_ID, SuggestionCategory.BUG, "차트가 멈춰요"),
                        readSuggestion(5, WRITER_ID, ADMIN_ID, READ_AT)));

        SuggestionPageAppResponse page = service.getSuggestions("ALL", PageQuery.of(null, null));

        SuggestionAppResponse unread = page.suggestions().get(0);
        assertThat(unread.id()).isEqualTo(7);
        assertThat(unread.category()).isEqualTo("BUG");
        assertThat(unread.categoryLabel()).isEqualTo("오류 제보");
        assertThat(unread.content()).isEqualTo("차트가 멈춰요");
        assertThat(unread.status()).isEqualTo("NEW");
        assertThat(unread.createdAt()).isEqualTo("2027-01-01T03:00:00Z");
        assertThat(unread.author().userId()).isEqualTo(WRITER_ID);
        assertThat(unread.author().nickname()).isEqualTo("건의왕");
        assertThat(unread.readAt()).isNull();
        assertThat(unread.readBy()).isNull();

        SuggestionAppResponse read = page.suggestions().get(1);
        assertThat(read.status()).isEqualTo("READ");
        assertThat(read.readAt()).isEqualTo("2027-01-01T09:00:00Z");
        assertThat(read.readBy().userId()).isEqualTo(ADMIN_ID);
        assertThat(read.readBy().nickname()).isEqualTo("관리자");
    }

    @Test
    void 여러_건이어도_사용자는_한_번에_읽는다() {
        when(suggestionRepository.findLatest(Long.MAX_VALUE, PageRequest.of(0, 21)))
                .thenReturn(List.of(
                        suggestion(7, WRITER_ID, SuggestionCategory.BUG, "하나"),
                        readSuggestion(5, WRITER_ID, ADMIN_ID, READ_AT),
                        readSuggestion(4, WRITER_ID, OTHER_ADMIN_ID, READ_AT)));

        service.getSuggestions("ALL", PageQuery.of(null, null));

        verify(userReader).findAllByIds(Set.of(WRITER_ID, ADMIN_ID, OTHER_ADMIN_ID));
    }

    @Test
    void 찾을_수_없는_사용자는_비워서_돌려준다() {
        when(suggestionRepository.findLatest(Long.MAX_VALUE, PageRequest.of(0, 21)))
                .thenReturn(List.of(readSuggestion(5, GONE_ID, GONE_ID, READ_AT)));

        SuggestionAppResponse response = service.getSuggestions("ALL", PageQuery.of(null, null)).suggestions().get(0);

        assertThat(response.author()).isNull();
        assertThat(response.readBy()).isNull();
        assertThat(response.status()).isEqualTo("READ");
        assertThat(response.readAt()).isEqualTo("2027-01-01T09:00:00Z");
    }

    @Test
    void 읽은_건의만_골라_볼_수_있고_상태는_대소문자를_가리지_않는다() {
        when(suggestionRepository.findLatestByStatus(SuggestionStatus.READ, Long.MAX_VALUE, PageRequest.of(0, 21)))
                .thenReturn(List.of(readSuggestion(5, WRITER_ID, ADMIN_ID, READ_AT)));

        for (String status : new String[]{"READ", "read", " Read "}) {
            assertThat(service.getSuggestions(status, PageQuery.of(null, null)).suggestions())
                    .extracting(SuggestionAppResponse::id).containsExactly(5L);
        }
        verify(suggestionRepository, never()).findLatest(anyLong(), any());
    }

    @Test
    void 모르는_상태로는_목록을_읽을_수_없다() {
        assertThatThrownBy(() -> service.getSuggestions("DONE", PageQuery.of(null, null)))
                .isInstanceOf(MockBitException.class)
                .extracting("errorCode").isEqualTo(MockbitErrorCode.INVALID_FEED_CONDITION);
    }

    @Test
    void 건의가_더_있으면_다음_위치를_알려_준다() {
        when(suggestionRepository.findLatest(10L, PageRequest.of(0, 3)))
                .thenReturn(List.of(
                        suggestion(9, WRITER_ID, SuggestionCategory.OTHER, "아홉"),
                        suggestion(8, WRITER_ID, SuggestionCategory.OTHER, "여덟"),
                        suggestion(7, WRITER_ID, SuggestionCategory.OTHER, "일곱")));

        SuggestionPageAppResponse page = service.getSuggestions("all", PageQuery.of("10", "2"));

        assertThat(page.suggestions()).extracting(SuggestionAppResponse::id).containsExactly(9L, 8L);
        assertThat(page.nextCursor()).isEqualTo("8");
        assertThat(page.newCount()).isEqualTo(4);
    }

    @Test
    void 건의가_없으면_빈_목록과_읽지_않은_수를_돌려준다() {
        when(suggestionRepository.findLatestByStatus(any(), anyLong(), any())).thenReturn(List.of());
        when(suggestionRepository.countByStatus(SuggestionStatus.NEW)).thenReturn(0L);

        SuggestionPageAppResponse page = service.getSuggestions(null, PageQuery.of(null, null));

        assertThat(page.suggestions()).isEmpty();
        assertThat(page.nextCursor()).isNull();
        assertThat(page.newCount()).isZero();
        verify(userReader, never()).findAllByIds(anyCollection());
    }

    @Test
    void 건의_한_건을_읽어도_읽음으로_바뀌지는_않는다() {
        Suggestion suggestion = suggestion(7, WRITER_ID, SuggestionCategory.BUG, "차트가 멈춰요");
        when(suggestionRepository.findById(7L)).thenReturn(Optional.of(suggestion));

        SuggestionAppResponse response = service.getSuggestion(7L);

        assertThat(response.id()).isEqualTo(7);
        assertThat(response.status()).isEqualTo("NEW");
        assertThat(suggestion.isNew()).isTrue();
        verify(suggestionRepository, never()).flush();
    }

    @Test
    void 없는_건의는_읽을_수_없다() {
        when(suggestionRepository.findById(404L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getSuggestion(404L))
                .isInstanceOf(MockBitException.class)
                .hasMessage("존재하지 않는 건의입니다.")
                .extracting("errorCode").isEqualTo(MockbitErrorCode.SUGGESTION_NOT_FOUND);
        assertThatThrownBy(() -> service.markRead(ADMIN_ID, 404L))
                .extracting("errorCode").isEqualTo(MockbitErrorCode.SUGGESTION_NOT_FOUND);
    }

    @Test
    void 읽음으로_바꾸면_읽은_관리자와_시각을_적어_돌려준다() {
        Suggestion suggestion = suggestion(7, WRITER_ID, SuggestionCategory.BUG, "차트가 멈춰요");
        when(suggestionRepository.findById(7L)).thenReturn(Optional.of(suggestion));

        SuggestionAppResponse response = service.markRead(ADMIN_ID, 7L);

        assertThat(suggestion.getStatus()).isEqualTo(SuggestionStatus.READ);
        assertThat(suggestion.getReadBy()).isEqualTo(ADMIN_ID);
        assertThat(suggestion.getReadAt()).isEqualTo(NOW);
        assertThat(response.status()).isEqualTo("READ");
        assertThat(response.readAt()).isEqualTo("2027-01-02T03:00:00Z");
        assertThat(response.readBy().nickname()).isEqualTo("관리자");
        assertThat(response.author().nickname()).isEqualTo("건의왕");
        verify(suggestionRepository).flush();
    }

    @Test
    void 이미_읽은_건의를_다시_읽음으로_바꿔도_처음_기록을_그대로_돌려준다() {
        Suggestion suggestion = readSuggestion(5, WRITER_ID, ADMIN_ID, READ_AT);
        when(suggestionRepository.findById(5L)).thenReturn(Optional.of(suggestion));

        SuggestionAppResponse response = service.markRead(OTHER_ADMIN_ID, 5L);

        assertThat(suggestion.getReadBy()).isEqualTo(ADMIN_ID);
        assertThat(suggestion.getReadAt()).isEqualTo(READ_AT);
        assertThat(response.readBy().userId()).isEqualTo(ADMIN_ID);
        assertThat(response.readAt()).isEqualTo("2027-01-01T09:00:00Z");
        verify(suggestionRepository, never()).flush();
    }
}
