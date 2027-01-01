package com.example.mockbit.community;

import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.community.domain.Comment;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CommentTest {

    @Test
    void 댓글_내용은_앞뒤_공백을_빼고_담는다() {
        Comment comment = new Comment(10L, 1L, null, "  좋은 글이네요 \n");

        assertThat(comment.getContent()).isEqualTo("좋은 글이네요");
        assertThat(comment.getPostId()).isEqualTo(10L);
        assertThat(comment.getAuthorId()).isEqualTo(1L);
    }

    @Test
    void 내용이_비어_있으면_만들_수_없다() {
        for (String content : new String[]{null, "", "   ", "\n\t "}) {
            assertThatThrownBy(() -> new Comment(10L, 1L, null, content))
                    .isInstanceOf(MockBitException.class)
                    .hasMessage("댓글 내용을 입력해주세요.")
                    .extracting("errorCode").isEqualTo(MockbitErrorCode.COMMENT_CONTENT_EMPTY);
        }
    }

    @Test
    void 내용은_300자까지_쓸_수_있다() {
        assertThat(Comment.MAX_CONTENT_LENGTH).isEqualTo(300);
        assertThat(new Comment(10L, 1L, null, "가".repeat(300)).getContent()).hasSize(300);
        // 앞뒤 공백은 글자 수에 세지 않는다.
        assertThat(new Comment(10L, 1L, null, "  " + "가".repeat(300) + "  ").getContent()).hasSize(300);

        assertThatThrownBy(() -> new Comment(10L, 1L, null, "가".repeat(301)))
                .isInstanceOf(MockBitException.class)
                .hasMessage("댓글은 300자까지 쓸 수 있습니다.")
                .extracting("errorCode").isEqualTo(MockbitErrorCode.COMMENT_CONTENT_TOO_LONG);
    }

    @Test
    void 부모_댓글이_있으면_답글이다() {
        assertThat(new Comment(10L, 1L, null, "댓글").isReply()).isFalse();

        Comment reply = new Comment(10L, 1L, 100L, "답글");

        assertThat(reply.isReply()).isTrue();
        assertThat(reply.getParentId()).isEqualTo(100L);
    }

    @Test
    void 쓴_사람인지_알려_주고_로그아웃_상태면_아니라고_답한다() {
        Comment comment = new Comment(10L, 1L, null, "댓글");

        assertThat(comment.isWrittenBy(1L)).isTrue();
        assertThat(comment.isWrittenBy(2L)).isFalse();
        assertThat(comment.isWrittenBy(null)).isFalse();
    }
}
