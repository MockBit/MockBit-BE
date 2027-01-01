package com.example.mockbit.suggestion;

import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.suggestion.domain.Suggestion;
import com.example.mockbit.suggestion.domain.SuggestionCategory;
import com.example.mockbit.suggestion.domain.SuggestionStatus;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SuggestionTest {

    private static final Instant READ_AT = Instant.parse("2027-01-02T00:00:00Z");

    @Test
    void 새_건의는_읽지_않은_상태로_만들어진다() {
        Suggestion suggestion = new Suggestion(1L, SuggestionCategory.BUG, "차트가 가끔 멈춰요");

        assertThat(suggestion.getUserId()).isEqualTo(1L);
        assertThat(suggestion.getCategory()).isEqualTo(SuggestionCategory.BUG);
        assertThat(suggestion.getContent()).isEqualTo("차트가 가끔 멈춰요");
        assertThat(suggestion.getStatus()).isEqualTo(SuggestionStatus.NEW);
        assertThat(suggestion.isNew()).isTrue();
        assertThat(suggestion.getReadBy()).isNull();
        assertThat(suggestion.getReadAt()).isNull();
    }

    @Test
    void 내용의_앞뒤_공백은_뺀다() {
        assertThat(Suggestion.validated("  \n 알림 기능이 있으면 좋겠어요 \t ")).isEqualTo("알림 기능이 있으면 좋겠어요");
        assertThat(new Suggestion(1L, SuggestionCategory.FEATURE, "  다크 모드  ").getContent()).isEqualTo("다크 모드");
    }

    @Test
    void 내용_가운데의_줄바꿈은_그대로_둔다() {
        assertThat(Suggestion.validated("첫 줄\n둘째 줄")).isEqualTo("첫 줄\n둘째 줄");
    }

    @Test
    void 내용이_비어_있으면_받지_않는다() {
        for (String empty : new String[]{null, "", "   ", "\n\t "}) {
            assertThatThrownBy(() -> Suggestion.validated(empty))
                    .isInstanceOf(MockBitException.class)
                    .hasMessage("건의 내용을 입력해주세요.")
                    .extracting("errorCode").isEqualTo(MockbitErrorCode.SUGGESTION_CONTENT_EMPTY);
        }
    }

    @Test
    void 내용은_1000자까지_쓸_수_있다() {
        String max = "가".repeat(Suggestion.MAX_CONTENT_LENGTH);

        assertThat(Suggestion.validated(max)).hasSize(1000);
        // 앞뒤 공백은 글자 수에 넣지 않는다.
        assertThat(Suggestion.validated("  " + max + "  ")).hasSize(1000);
        assertThatThrownBy(() -> Suggestion.validated(max + "나"))
                .isInstanceOf(MockBitException.class)
                .hasMessage("건의는 1000자까지 쓸 수 있습니다.")
                .extracting("errorCode").isEqualTo(MockbitErrorCode.SUGGESTION_CONTENT_TOO_LONG);
    }

    @Test
    void 관리자가_읽으면_읽은_사람과_시각을_적는다() {
        Suggestion suggestion = new Suggestion(1L, SuggestionCategory.OTHER, "고맙습니다");

        suggestion.markRead(99L, READ_AT);

        assertThat(suggestion.getStatus()).isEqualTo(SuggestionStatus.READ);
        assertThat(suggestion.isNew()).isFalse();
        assertThat(suggestion.getReadBy()).isEqualTo(99L);
        assertThat(suggestion.getReadAt()).isEqualTo(READ_AT);
    }

    @Test
    void 이미_읽은_건의를_다시_읽어도_처음_읽은_기록은_바뀌지_않는다() {
        Suggestion suggestion = new Suggestion(1L, SuggestionCategory.OTHER, "고맙습니다");
        suggestion.markRead(99L, READ_AT);

        suggestion.markRead(98L, READ_AT.plusSeconds(3600));

        assertThat(suggestion.getStatus()).isEqualTo(SuggestionStatus.READ);
        assertThat(suggestion.getReadBy()).isEqualTo(99L);
        assertThat(suggestion.getReadAt()).isEqualTo(READ_AT);
    }

    @Test
    void 건의_종류에는_화면에_보일_이름이_있다() {
        assertThat(SuggestionCategory.values()).extracting(SuggestionCategory::label)
                .containsExactly("기능 제안", "오류 제보", "불편 사항", "기타");
    }
}
