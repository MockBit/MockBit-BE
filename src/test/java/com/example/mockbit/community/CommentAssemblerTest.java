package com.example.mockbit.community;

import com.example.mockbit.community.application.CommentAssembler;
import com.example.mockbit.community.application.response.CommentAppResponse;
import com.example.mockbit.community.domain.repository.CommentLikeRepository;
import com.example.mockbit.community.domain.repository.CommentRepository;
import com.example.mockbit.user.application.UserReader;
import com.example.mockbit.user.domain.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.example.mockbit.community.CommunityFixtures.comment;
import static com.example.mockbit.community.CommunityFixtures.user;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class CommentAssemblerTest {

    private UserReader userReader;
    private CommentRepository commentRepository;
    private CommentLikeRepository commentLikeRepository;
    private CommentAssembler assembler;

    private final User alice = user(1, "앨리스");
    private final User bob = user(2, "바비");

    @BeforeEach
    void setUp() {
        userReader = mock(UserReader.class);
        commentRepository = mock(CommentRepository.class);
        commentLikeRepository = mock(CommentLikeRepository.class);
        assembler = new CommentAssembler(userReader, commentRepository, commentLikeRepository);
        alice.changeProfileImage("default-rabbit.svg");
        when(userReader.findAllByIds(Set.of(1L, 2L))).thenReturn(Map.of(1L, alice, 2L, bob));
    }

    @Test
    void 글쓴이_정보와_좋아요_수와_답글_수와_보는_사람_기준의_표시를_붙인다() {
        when(commentLikeRepository.countByCommentIds(List.of(100L, 101L)))
                .thenReturn(List.of(new Object[]{100L, 4L}, new Object[]{101L, 1L}));
        when(commentRepository.countRepliesByParentIds(List.of(100L, 101L)))
                .thenReturn(List.<Object[]>of(new Object[]{100L, 1L}));
        when(commentLikeRepository.findLikedCommentIds(2L, List.of(100L, 101L))).thenReturn(List.of(100L));

        List<CommentAppResponse> responses = assembler.assemble(
                List.of(comment(100, 10, 1, null, "앨리스의 댓글"), comment(101, 10, 2, 100L, "밥의 답글")), 2L);

        assertThat(responses.get(0)).isEqualTo(new CommentAppResponse(
                100L, 10L, null, "앨리스의 댓글", "2026-12-31T03:00:00Z",
                new com.example.mockbit.community.application.response.PostAuthorAppResponse(
                        1L, "앨리스", "/api/profile-images/default-rabbit.svg"),
                4, true, 1, false));
        CommentAppResponse reply = responses.get(1);
        assertThat(reply.parentId()).isEqualTo(100L);
        assertThat(reply.author().nickname()).isEqualTo("바비");
        assertThat(reply.author().profileImageUrl()).isNull();
        assertThat(reply.likeCount()).isEqualTo(1);
        assertThat(reply.liked()).isFalse();
        assertThat(reply.replyCount()).isZero();
        assertThat(reply.mine()).isTrue();
    }

    @Test
    void 댓글이_여러_개여도_종류별로_한_번씩만_읽는다() {
        assembler.assemble(List.of(
                comment(100, 10, 1, null, "a"), comment(101, 10, 2, null, "b"), comment(102, 10, 1, null, "c")), 2L);

        verify(userReader, times(1)).findAllByIds(any());
        verify(commentLikeRepository, times(1)).countByCommentIds(List.of(100L, 101L, 102L));
        verify(commentRepository, times(1)).countRepliesByParentIds(List.of(100L, 101L, 102L));
        verify(commentLikeRepository, times(1)).findLikedCommentIds(2L, List.of(100L, 101L, 102L));
    }

    @Test
    void 글쓴이를_찾지_못한_댓글도_빠뜨리지_않는다() {
        when(userReader.findAllByIds(Set.of(9L))).thenReturn(Map.of());

        CommentAppResponse response = assembler.assemble(comment(100, 10, 9, null, "주인 없는 댓글"), null);

        assertThat(response.author().userId()).isEqualTo(9L);
        assertThat(response.author().nickname()).isEqualTo("알 수 없음");
        assertThat(response.liked()).isFalse();
        assertThat(response.mine()).isFalse();
    }

    @Test
    void 댓글이_없으면_아무것도_읽지_않는다() {
        assertThat(assembler.assemble(List.of(), 1L)).isEmpty();

        verifyNoInteractions(userReader, commentRepository, commentLikeRepository);
    }
}
