package com.example.mockbit.community;

import com.example.mockbit.community.application.CursorPage;
import com.example.mockbit.community.application.LatestPostFeedReader;
import com.example.mockbit.community.application.PageQuery;
import com.example.mockbit.community.application.PostFeedScope;
import com.example.mockbit.community.application.PostSort;
import com.example.mockbit.community.domain.Post;
import com.example.mockbit.community.domain.repository.PostRepository;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageRequest;

import java.util.List;

import static com.example.mockbit.community.CommunityFixtures.post;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class LatestPostFeedReaderTest {

    private final PostRepository postRepository = mock(PostRepository.class);
    private final LatestPostFeedReader reader = new LatestPostFeedReader(postRepository);

    @Test
    void 최신순을_맡는다() {
        assertThat(reader.sort()).isEqualTo(PostSort.LATEST);
    }

    @Test
    void 처음에는_가장_최근_글부터_읽고_다음_글이_있으면_마지막_글_번호를_커서로_준다() {
        when(postRepository.findLatest(Long.MAX_VALUE, PageRequest.of(0, 3)))
                .thenReturn(List.of(post(30, 1, "c"), post(20, 2, "b"), post(10, 1, "a")));

        CursorPage<Post> page = reader.read(PostFeedScope.everyone(), PageQuery.first(2));

        assertThat(page.items()).extracting(Post::getId).containsExactly(30L, 20L);
        assertThat(page.nextCursor()).isEqualTo("20");
    }

    @Test
    void 커서를_받으면_그_글보다_앞선_글부터_읽고_더_없으면_커서를_비운다() {
        when(postRepository.findLatest(20L, PageRequest.of(0, 3))).thenReturn(List.of(post(10, 1, "a")));

        CursorPage<Post> page = reader.read(PostFeedScope.everyone(), new PageQuery("20", 2));

        assertThat(page.items()).extracting(Post::getId).containsExactly(10L);
        assertThat(page.nextCursor()).isNull();
    }

    @Test
    void 범위에_따라_글쓴이의_글이나_팔로우한_사람의_글만_읽는다() {
        when(postRepository.findLatestByAuthor(7L, Long.MAX_VALUE, PageRequest.of(0, 21))).thenReturn(List.of(post(5, 7, "mine")));
        when(postRepository.findLatestOfFollowees(3L, 50L, PageRequest.of(0, 11))).thenReturn(List.of(post(40, 9, "followee")));

        assertThat(reader.read(PostFeedScope.writtenBy(7L), PageQuery.of(null, null)).items())
                .extracting(Post::getContent).containsExactly("mine");
        assertThat(reader.read(PostFeedScope.followedBy(3L), new PageQuery("50", 10)).items())
                .extracting(Post::getContent).containsExactly("followee");

        verify(postRepository).findLatestByAuthor(7L, Long.MAX_VALUE, PageRequest.of(0, 21));
        verify(postRepository).findLatestOfFollowees(3L, 50L, PageRequest.of(0, 11));
        verifyNoMoreInteractions(postRepository);
    }
}
