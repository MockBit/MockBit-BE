package com.example.mockbit.suggestion;

import com.example.mockbit.common.exception.AuthenticationException;
import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.community.application.PageQuery;
import com.example.mockbit.suggestion.application.SuggestionService;
import com.example.mockbit.suggestion.application.request.SuggestionCreateAppRequest;
import com.example.mockbit.suggestion.application.response.MySuggestionAppResponse;
import com.example.mockbit.suggestion.application.response.MySuggestionPageAppResponse;
import com.example.mockbit.suggestion.application.response.SuggestionCategoriesAppResponse;
import com.example.mockbit.suggestion.application.response.SuggestionCreatedAppResponse;
import com.example.mockbit.suggestion.domain.Suggestion;
import com.example.mockbit.suggestion.domain.SuggestionCategory;
import com.example.mockbit.suggestion.domain.SuggestionStatus;
import com.example.mockbit.suggestion.domain.repository.SuggestionRepository;
import com.example.mockbit.support.MutableClock;
import com.example.mockbit.user.application.UserReader;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static com.example.mockbit.suggestion.SuggestionFixtures.readSuggestion;
import static com.example.mockbit.suggestion.SuggestionFixtures.suggestion;
import static com.example.mockbit.suggestion.SuggestionFixtures.user;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class SuggestionServiceTest {

    private static final Long USER_ID = 1L;
    private static final Long NEW_ID = 77L;
    private static final Instant NOW = Instant.parse("2027-01-02T03:00:00Z");

    private SuggestionRepository suggestionRepository;
    private UserReader userReader;
    private MutableClock clock;
    private SuggestionService service;

    @BeforeEach
    void setUp() {
        suggestionRepository = mock(SuggestionRepository.class);
        userReader = mock(UserReader.class);
        clock = new MutableClock(NOW);
        service = new SuggestionService(suggestionRepository, userReader, clock);

        when(userReader.getMemberForUpdate(USER_ID)).thenReturn(user(USER_ID, "건의왕"));
        when(userReader.getMember(USER_ID)).thenReturn(user(USER_ID, "건의왕"));
        // 저장하면 번호가 붙는다.
        when(suggestionRepository.save(any(Suggestion.class))).thenAnswer(invocation -> {
            Suggestion saved = invocation.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", NEW_ID);
            return saved;
        });
    }

    private Suggestion saved() {
        ArgumentCaptor<Suggestion> captor = ArgumentCaptor.forClass(Suggestion.class);
        verify(suggestionRepository).save(captor.capture());
        return captor.getValue();
    }

    @Test
    void 건의를_보내면_읽지_않은_상태로_저장하고_번호를_돌려준다() {
        SuggestionCreatedAppResponse response =
                service.submit(USER_ID, new SuggestionCreateAppRequest("FEATURE", "  알림 기능이 있으면 좋겠어요  "));

        assertThat(response.id()).isEqualTo(NEW_ID);
        Suggestion saved = saved();
        assertThat(saved.getUserId()).isEqualTo(USER_ID);
        assertThat(saved.getCategory()).isEqualTo(SuggestionCategory.FEATURE);
        assertThat(saved.getContent()).isEqualTo("알림 기능이 있으면 좋겠어요");
        assertThat(saved.getStatus()).isEqualTo(SuggestionStatus.NEW);
    }

    @Test
    void 종류는_대소문자와_앞뒤_공백을_가리지_않는다() {
        service.submit(USER_ID, new SuggestionCreateAppRequest(" bug ", "차트가 멈춰요"));

        assertThat(saved().getCategory()).isEqualTo(SuggestionCategory.BUG);
    }

    @Test
    void 종류가_없거나_틀리면_받지_않는다() {
        for (String category : new String[]{null, "", "  ", "COMPLAINT", "FEATURE,BUG"}) {
            assertThatThrownBy(() -> service.submit(USER_ID, new SuggestionCreateAppRequest(category, "내용")))
                    .isInstanceOf(MockBitException.class)
                    .hasMessage("올바르지 않은 건의입니다.")
                    .extracting("errorCode").isEqualTo(MockbitErrorCode.INVALID_SUGGESTION);
        }

        verifyNoInteractions(suggestionRepository, userReader);
    }

    @Test
    void 내용이_비어_있거나_너무_길면_받지_않는다() {
        assertThatThrownBy(() -> service.submit(USER_ID, new SuggestionCreateAppRequest("OTHER", "   ")))
                .extracting("errorCode").isEqualTo(MockbitErrorCode.SUGGESTION_CONTENT_EMPTY);
        assertThatThrownBy(() -> service.submit(USER_ID, new SuggestionCreateAppRequest("OTHER", null)))
                .extracting("errorCode").isEqualTo(MockbitErrorCode.SUGGESTION_CONTENT_EMPTY);
        assertThatThrownBy(() -> service.submit(USER_ID, new SuggestionCreateAppRequest("OTHER", "가".repeat(1001))))
                .extracting("errorCode").isEqualTo(MockbitErrorCode.SUGGESTION_CONTENT_TOO_LONG);

        verifyNoInteractions(suggestionRepository, userReader);
    }

    @Test
    void 사용자_행을_잠근_뒤에_최근_24시간의_건의_수를_세고_저장한다() {
        service.submit(USER_ID, new SuggestionCreateAppRequest("OTHER", "고맙습니다"));

        InOrder order = inOrder(userReader, suggestionRepository);
        order.verify(userReader).getMemberForUpdate(USER_ID);
        order.verify(suggestionRepository).countByUserIdSince(USER_ID, NOW.minus(Duration.ofDays(1)));
        order.verify(suggestionRepository).save(any(Suggestion.class));
    }

    @Test
    void 최근_24시간에_열_건을_보냈으면_더_보낼_수_없다() {
        when(suggestionRepository.countByUserIdSince(eq(USER_ID), any())).thenReturn(10L);

        assertThatThrownBy(() -> service.submit(USER_ID, new SuggestionCreateAppRequest("OTHER", "열한 번째")))
                .isInstanceOf(MockBitException.class)
                .hasMessage("건의는 하루에 10건까지 보낼 수 있습니다. 내일 다시 보내주세요.")
                .extracting("errorCode").isEqualTo(MockbitErrorCode.SUGGESTION_LIMIT_EXCEEDED);

        verify(suggestionRepository, never()).save(any());
    }

    @Test
    void 아홉_건을_보냈으면_한_건을_더_보낼_수_있다() {
        when(suggestionRepository.countByUserIdSince(eq(USER_ID), any())).thenReturn(9L);

        assertThat(service.submit(USER_ID, new SuggestionCreateAppRequest("OTHER", "열 번째")).id()).isEqualTo(NEW_ID);
    }

    @Test
    void 한도는_지금_시각에서_24시간_전부터_센다() {
        clock.advance(Duration.ofHours(5));

        service.submit(USER_ID, new SuggestionCreateAppRequest("OTHER", "다섯 시간 뒤"));

        verify(suggestionRepository).countByUserIdSince(USER_ID, NOW.plus(Duration.ofHours(5)).minus(Duration.ofDays(1)));
    }

    @Test
    void 탈퇴한_사용자의_토큰으로는_건의를_보낼_수_없다() {
        when(userReader.getMemberForUpdate(USER_ID))
                .thenThrow(new AuthenticationException(MockbitErrorCode.ONLY_FOR_MEMBER));

        assertThatThrownBy(() -> service.submit(USER_ID, new SuggestionCreateAppRequest("OTHER", "내용")))
                .isInstanceOf(AuthenticationException.class);

        verifyNoInteractions(suggestionRepository);
    }

    @Test
    void 내가_보낸_건의를_최근_것부터_읽는다() {
        Instant readAt = Instant.parse("2027-01-02T01:00:00Z");
        when(suggestionRepository.findLatestByUserId(USER_ID, Long.MAX_VALUE, PageRequest.of(0, 21)))
                .thenReturn(List.of(
                        suggestion(5, USER_ID, SuggestionCategory.BUG, "차트가 멈춰요"),
                        readSuggestion(3, USER_ID, 99L, readAt)));

        MySuggestionPageAppResponse page = service.getMine(USER_ID, PageQuery.of(null, null));

        assertThat(page.nextCursor()).isNull();
        assertThat(page.suggestions()).containsExactly(
                new MySuggestionAppResponse(5L, "BUG", "오류 제보", "차트가 멈춰요", "NEW", "2027-01-01T03:00:00Z", null),
                new MySuggestionAppResponse(3L, "FEATURE", "기능 제안", "읽은 건의 3", "READ", "2027-01-01T03:00:00Z",
                        "2027-01-02T01:00:00Z"));
    }

    @Test
    void 내가_보낸_건의가_더_있으면_다음_위치를_알려_준다() {
        when(suggestionRepository.findLatestByUserId(USER_ID, 10L, PageRequest.of(0, 3)))
                .thenReturn(List.of(
                        suggestion(9, USER_ID, SuggestionCategory.OTHER, "아홉"),
                        suggestion(8, USER_ID, SuggestionCategory.OTHER, "여덟"),
                        suggestion(7, USER_ID, SuggestionCategory.OTHER, "일곱")));

        MySuggestionPageAppResponse page = service.getMine(USER_ID, PageQuery.of("10", "2"));

        assertThat(page.suggestions()).extracting(MySuggestionAppResponse::id).containsExactly(9L, 8L);
        assertThat(page.nextCursor()).isEqualTo("8");
    }

    @Test
    void 보낸_건의가_없으면_빈_목록을_돌려준다() {
        when(suggestionRepository.findLatestByUserId(eq(USER_ID), anyLong(), any())).thenReturn(List.of());

        MySuggestionPageAppResponse page = service.getMine(USER_ID, PageQuery.of(null, null));

        assertThat(page.suggestions()).isEmpty();
        assertThat(page.nextCursor()).isNull();
    }

    @Test
    void 탈퇴한_사용자의_토큰으로는_보낸_건의를_볼_수_없다() {
        when(userReader.getMember(USER_ID)).thenThrow(new AuthenticationException(MockbitErrorCode.ONLY_FOR_MEMBER));

        assertThatThrownBy(() -> service.getMine(USER_ID, PageQuery.of(null, null)))
                .isInstanceOf(AuthenticationException.class);

        verifyNoInteractions(suggestionRepository);
    }

    @Test
    void 탈퇴할_때_그_사용자의_건의를_모두_지운다() {
        when(suggestionRepository.deleteByUserId(USER_ID)).thenReturn(3);

        service.removeAllOf(USER_ID);

        verify(suggestionRepository).deleteByUserId(USER_ID);
    }

    @Test
    void 건의_종류와_한도를_알려_준다() {
        SuggestionCategoriesAppResponse response = service.getCategories();

        assertThat(response.categories()).extracting(SuggestionCategoriesAppResponse.Item::code)
                .containsExactly("FEATURE", "BUG", "INCONVENIENCE", "OTHER");
        assertThat(response.categories()).extracting(SuggestionCategoriesAppResponse.Item::label)
                .containsExactly("기능 제안", "오류 제보", "불편 사항", "기타");
        assertThat(response.maxContentLength()).isEqualTo(1000);
        assertThat(response.dailyLimit()).isEqualTo(10);
    }
}
