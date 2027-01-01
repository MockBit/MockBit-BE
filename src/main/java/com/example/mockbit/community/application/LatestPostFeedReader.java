package com.example.mockbit.community.application;

import com.example.mockbit.community.domain.Post;
import com.example.mockbit.community.domain.repository.PostRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 최신순. 글 번호가 큰 것부터 읽고, 커서는 마지막으로 읽은 글의 번호다.
 */
@Component
@RequiredArgsConstructor
public class LatestPostFeedReader implements PostFeedReader {

    private final PostRepository postRepository;

    @Override
    public PostSort sort() {
        return PostSort.LATEST;
    }

    @Override
    public CursorPage<Post> read(PostFeedScope scope, PageQuery query) {
        return CursorPage.of(find(scope, query), query.size(), Post::getId);
    }

    private List<Post> find(PostFeedScope scope, PageQuery query) {
        if (scope.authorId() != null) {
            return postRepository.findLatestByAuthor(scope.authorId(), query.beforeId(), query.limitWithLookahead());
        }
        if (scope.followerId() != null) {
            return postRepository.findLatestOfFollowees(scope.followerId(), query.beforeId(), query.limitWithLookahead());
        }
        return postRepository.findLatest(query.beforeId(), query.limitWithLookahead());
    }
}
