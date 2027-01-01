package com.example.mockbit.community;

import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.community.application.CursorPage;
import com.example.mockbit.community.application.PageQuery;
import com.example.mockbit.community.application.PostFeed;
import com.example.mockbit.community.application.PostSort;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PageQueryTest {

    @Test
    void 조건을_생략하면_처음부터_20개다() {
        for (PageQuery query : new PageQuery[]{PageQuery.of(null, null), PageQuery.of(" ", "")}) {
            assertThat(query.cursor()).isNull();
            assertThat(query.size()).isEqualTo(20);
            assertThat(query.beforeId()).isEqualTo(Long.MAX_VALUE);
            assertThat(query.limitWithLookahead().getPageSize()).isEqualTo(21);
        }
    }

    @Test
    void 개수는_50개까지이고_넘으면_50개로_맞춘다() {
        assertThat(PageQuery.of(null, "1").size()).isEqualTo(1);
        assertThat(PageQuery.of(null, " 50 ").size()).isEqualTo(50);
        assertThat(PageQuery.of(null, "500").size()).isEqualTo(50);
    }

    @Test
    void 틀린_개수와_커서는_거부한다() {
        for (String size : new String[]{"0", "-1", "many", "1.5"}) {
            assertThatThrownBy(() -> PageQuery.of(null, size))
                    .extracting("errorCode").isEqualTo(MockbitErrorCode.INVALID_FEED_CONDITION);
        }
        for (String cursor : new String[]{"abc", "0", "-5", "1.5", "9999999999999999999999"}) {
            assertThatThrownBy(() -> PageQuery.of(cursor, null).beforeId())
                    .extracting("errorCode").isEqualTo(MockbitErrorCode.INVALID_FEED_CONDITION);
        }
        assertThat(PageQuery.of(" 42 ", null).beforeId()).isEqualTo(42L);
    }

    @Test
    void 번호가_작은_것부터_읽는_목록은_처음이면_맨_앞부터이고_커서가_있으면_그_번호_다음부터다() {
        // 댓글처럼 먼저 쓴 것부터 읽는 목록. 처음에는 0보다 큰 것, 곧 전부다.
        assertThat(PageQuery.of(null, null).afterId()).isZero();
        assertThat(PageQuery.of("  ", null).afterId()).isZero();
        assertThat(PageQuery.first(20).afterId()).isZero();
        assertThat(PageQuery.of(" 42 ", null).afterId()).isEqualTo(42L);
        assertThat(new PageQuery("1", 20).afterId()).isEqualTo(1L);
        // 같은 조건을 큰 번호부터 읽는 목록으로 읽으면 처음은 가장 큰 번호부터다.
        assertThat(PageQuery.first(20).beforeId()).isEqualTo(Long.MAX_VALUE);
    }

    @Test
    void 번호가_작은_것부터_읽는_목록도_틀린_커서는_거부한다() {
        for (String cursor : new String[]{"abc", "0", "-5", "1.5", "9999999999999999999999"}) {
            assertThatThrownBy(() -> PageQuery.of(cursor, null).afterId())
                    .extracting("errorCode").isEqualTo(MockbitErrorCode.INVALID_FEED_CONDITION);
        }
    }

    @Test
    void 하나_더_읽힌_줄이_있으면_다음_커서를_준다() {
        CursorPage<Long> more = CursorPage.of(List.of(9L, 8L, 7L), 2, id -> id);
        assertThat(more.items()).containsExactly(9L, 8L);
        assertThat(more.nextCursor()).isEqualTo("8");

        CursorPage<Long> last = CursorPage.of(List.of(9L, 8L), 2, id -> id);
        assertThat(last.items()).containsExactly(9L, 8L);
        assertThat(last.nextCursor()).isNull();

        assertThat(CursorPage.of(List.<Long>of(), 2, id -> id).items()).isEmpty();
    }

    @Test
    void 정렬과_범위는_생략하면_최신순_전체이고_모르는_값은_거부한다() {
        assertThat(PostSort.from(null)).isEqualTo(PostSort.LATEST);
        assertThat(PostSort.from(" latest ")).isEqualTo(PostSort.LATEST);
        assertThat(PostFeed.from("")).isEqualTo(PostFeed.ALL);
        assertThat(PostFeed.from("following")).isEqualTo(PostFeed.FOLLOWING);

        assertThatThrownBy(() -> PostSort.from("POPULAR"))
                .extracting("errorCode").isEqualTo(MockbitErrorCode.INVALID_FEED_CONDITION);
        assertThatThrownBy(() -> PostFeed.from("MINE"))
                .extracting("errorCode").isEqualTo(MockbitErrorCode.INVALID_FEED_CONDITION);
    }
}
