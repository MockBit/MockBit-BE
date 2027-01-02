package com.example.mockbit.community;

import com.example.mockbit.community.application.PostAssembler;
import com.example.mockbit.community.application.response.PostAppResponse;
import com.example.mockbit.community.application.response.PostImageAppResponse;
import com.example.mockbit.community.domain.Post;
import com.example.mockbit.community.domain.repository.CommentRepository;
import com.example.mockbit.community.domain.repository.PostImageRepository;
import com.example.mockbit.community.domain.repository.PostLikeRepository;
import com.example.mockbit.community.domain.repository.RepostRepository;
import com.example.mockbit.user.application.UserReader;
import com.example.mockbit.user.domain.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.example.mockbit.community.CommunityFixtures.imageOnlyPost;
import static com.example.mockbit.community.CommunityFixtures.post;
import static com.example.mockbit.community.CommunityFixtures.postImage;
import static com.example.mockbit.community.CommunityFixtures.user;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class PostAssemblerTest {

    private UserReader userReader;
    private PostLikeRepository postLikeRepository;
    private RepostRepository repostRepository;
    private CommentRepository commentRepository;
    private PostImageRepository postImageRepository;
    private PostAssembler assembler;

    private final User alice = user(1, "앨리스");
    private final User bob = user(2, "바비");

    @BeforeEach
    void setUp() {
        userReader = mock(UserReader.class);
        postLikeRepository = mock(PostLikeRepository.class);
        repostRepository = mock(RepostRepository.class);
        commentRepository = mock(CommentRepository.class);
        postImageRepository = mock(PostImageRepository.class);
        assembler = new PostAssembler(userReader, postLikeRepository, repostRepository, commentRepository, postImageRepository);
        alice.changeProfileImage("0123456789abcdef0123456789abcdef.jpg");
        when(userReader.findAllByIds(Set.of(1L, 2L))).thenReturn(Map.of(1L, alice, 2L, bob));
    }

    @Test
    void 글쓴이_정보와_보는_사람_기준의_표시를_붙인다() {
        Post first = post(10, 1, "앨리스의 글");
        first.increaseLikeCount();
        first.increaseLikeCount();
        first.increaseRepostCount();
        Post second = post(11, 2, "밥의 글");
        when(postLikeRepository.findLikedPostIds(2L, List.of(10L, 11L))).thenReturn(List.of(10L));
        when(repostRepository.findRepostedPostIds(2L, List.of(10L, 11L))).thenReturn(List.of(11L));
        when(commentRepository.countByPostIds(List.of(10L, 11L))).thenReturn(List.<Object[]>of(new Object[]{10L, 4L}));

        List<PostAppResponse> responses = assembler.assemble(List.of(first, second), 2L);

        PostAppResponse aliceWrote = responses.get(0);
        assertThat(aliceWrote.id()).isEqualTo(10L);
        assertThat(aliceWrote.content()).isEqualTo("앨리스의 글");
        assertThat(aliceWrote.createdAt()).isEqualTo("2026-12-31T03:00:00Z");
        assertThat(aliceWrote.author().userId()).isEqualTo(1L);
        assertThat(aliceWrote.author().nickname()).isEqualTo("앨리스");
        assertThat(aliceWrote.author().profileImageUrl()).isEqualTo("/api/profile-images/0123456789abcdef0123456789abcdef.jpg");
        assertThat(aliceWrote.likeCount()).isEqualTo(2);
        assertThat(aliceWrote.repostCount()).isEqualTo(1);
        assertThat(aliceWrote.commentCount()).isEqualTo(4);
        assertThat(aliceWrote.liked()).isTrue();
        assertThat(aliceWrote.reposted()).isFalse();
        assertThat(aliceWrote.mine()).isFalse();

        PostAppResponse bobWrote = responses.get(1);
        assertThat(bobWrote.author().profileImageUrl()).isNull();
        assertThat(bobWrote.commentCount()).isZero();
        assertThat(bobWrote.liked()).isFalse();
        assertThat(bobWrote.reposted()).isTrue();
        assertThat(bobWrote.mine()).isTrue();
    }

    @Test
    void 글마다_붙인_사진을_붙인_순서대로_싣고_사진이_없는_글은_빈_목록이다() {
        when(postImageRepository.findByPostIds(List.of(10L, 11L, 12L))).thenReturn(List.of(
                postImage(10, 0, "a.jpg", 1600, 900),
                postImage(10, 1, "b.png", 300, 400),
                postImage(12, 0, "c.jpg", 800, 800)));

        List<PostAppResponse> responses = assembler.assemble(
                List.of(post(10, 1, "사진 두 장"), post(11, 2, "글만"), imageOnlyPost(12, 1)), null);

        assertThat(responses.get(0).images()).containsExactly(
                new PostImageAppResponse("/api/post-images/a.jpg", 1600, 900),
                new PostImageAppResponse("/api/post-images/b.png", 300, 400));
        assertThat(responses.get(1).images()).isEmpty();
        assertThat(responses.get(2).content()).isEmpty();
        assertThat(responses.get(2).images()).containsExactly(new PostImageAppResponse("/api/post-images/c.jpg", 800, 800));
    }

    @Test
    void 글이_여러_개여도_글쓴이와_표시를_한_번씩만_읽는다() {
        assembler.assemble(List.of(post(10, 1, "a"), post(11, 2, "b"), post(12, 1, "c")), 2L);

        verify(userReader, times(1)).findAllByIds(any());
        verify(postLikeRepository, times(1)).findLikedPostIds(any(), any());
        verify(repostRepository, times(1)).findRepostedPostIds(any(), any());
        verify(commentRepository, times(1)).countByPostIds(List.of(10L, 11L, 12L));
        verify(postImageRepository, times(1)).findByPostIds(List.of(10L, 11L, 12L));
    }

    @Test
    void 로그아웃_상태면_표시는_모두_꺼지고_좋아요_기록을_읽지_않는다() {
        List<PostAppResponse> responses = assembler.assemble(List.of(post(10, 1, "a"), post(11, 2, "b")), null);

        assertThat(responses).allSatisfy(response -> {
            assertThat(response.liked()).isFalse();
            assertThat(response.reposted()).isFalse();
            assertThat(response.mine()).isFalse();
        });
        verifyNoInteractions(postLikeRepository, repostRepository);
    }

    @Test
    void 로그아웃_상태로_읽어도_댓글_수는_붙인다() {
        when(commentRepository.countByPostIds(List.of(10L, 11L)))
                .thenReturn(List.of(new Object[]{11L, 2L}, new Object[]{10L, 7L}));

        List<PostAppResponse> responses = assembler.assemble(List.of(post(10, 1, "a"), post(11, 2, "b")), null);

        assertThat(responses).extracting(PostAppResponse::commentCount).containsExactly(7L, 2L);
    }

    @Test
    void 글쓴이를_찾지_못한_글도_빠뜨리지_않는다() {
        when(userReader.findAllByIds(Set.of(9L))).thenReturn(Map.of());

        PostAppResponse response = assembler.assemble(post(10, 9, "주인 없는 글"), null);

        assertThat(response.author().userId()).isEqualTo(9L);
        assertThat(response.author().nickname()).isEqualTo("알 수 없음");
        assertThat(response.author().profileImageUrl()).isNull();
    }

    @Test
    void 글이_없으면_아무것도_읽지_않는다() {
        assertThat(assembler.assemble(List.of(), 1L)).isEmpty();

        verifyNoInteractions(userReader, postLikeRepository, repostRepository, commentRepository, postImageRepository);
    }
}
