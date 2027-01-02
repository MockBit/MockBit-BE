package com.example.mockbit.community;

import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.community.domain.Post;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PostTest {

    @Test
    void 앞뒤_공백을_뺀_내용으로_글을_만든다() {
        Post post = new Post(1L, "  오늘 롱 잡았습니다\n\n");

        assertThat(post.getContent()).isEqualTo("오늘 롱 잡았습니다");
        assertThat(post.getAuthorId()).isEqualTo(1L);
        assertThat(post.getLikeCount()).isZero();
        assertThat(post.getRepostCount()).isZero();
    }

    @Test
    void 내용이_없으면_만들_수_없다() {
        for (String content : new String[]{null, "", "   ", "\n\t "}) {
            assertThatThrownBy(() -> new Post(1L, content))
                    .isInstanceOf(MockBitException.class)
                    .extracting("errorCode").isEqualTo(MockbitErrorCode.POST_CONTENT_EMPTY);
        }
    }

    @Test
    void 사진이_붙는_글은_내용이_없어도_만들_수_있고_내용은_빈_문자열이다() {
        for (String content : new String[]{null, "", "   ", "\n\t "}) {
            assertThat(new Post(1L, content, true).getContent()).isEmpty();
        }
        assertThat(new Post(1L, "  차트  ", true).getContent()).isEqualTo("차트");
        assertThatThrownBy(() -> new Post(1L, "가".repeat(501), true))
                .extracting("errorCode").isEqualTo(MockbitErrorCode.POST_CONTENT_TOO_LONG);
        assertThatThrownBy(() -> new Post(1L, " ", false))
                .extracting("errorCode").isEqualTo(MockbitErrorCode.POST_CONTENT_EMPTY);
    }

    @Test
    void 내용은_500자까지다() {
        assertThat(new Post(1L, "가".repeat(500)).getContent()).hasSize(500);
        assertThat(new Post(1L, " " + "가".repeat(500) + " ").getContent()).hasSize(500);

        assertThatThrownBy(() -> new Post(1L, "가".repeat(501)))
                .isInstanceOf(MockBitException.class)
                .hasMessage("글은 500자까지 쓸 수 있습니다.")
                .extracting("errorCode").isEqualTo(MockbitErrorCode.POST_CONTENT_TOO_LONG);
    }

    @Test
    void 글쓴이인지_가려낸다() {
        Post post = new Post(1L, "글");

        assertThat(post.isWrittenBy(1L)).isTrue();
        assertThat(post.isWrittenBy(2L)).isFalse();
        assertThat(post.isWrittenBy(null)).isFalse();
    }

    @Test
    void 좋아요와_리포스트_수는_0_아래로_내려가지_않는다() {
        Post post = new Post(1L, "글");

        post.increaseLikeCount();
        post.increaseLikeCount();
        post.decreaseLikeCount();
        post.increaseRepostCount();
        assertThat(post.getLikeCount()).isEqualTo(1);
        assertThat(post.getRepostCount()).isEqualTo(1);

        post.decreaseLikeCount();
        post.decreaseLikeCount();
        post.decreaseRepostCount();
        post.decreaseRepostCount();
        assertThat(post.getLikeCount()).isZero();
        assertThat(post.getRepostCount()).isZero();
    }
}
