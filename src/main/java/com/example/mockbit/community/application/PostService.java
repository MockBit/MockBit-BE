package com.example.mockbit.community.application;

import com.example.mockbit.common.exception.AuthenticationException;
import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.community.application.request.PostCreateAppRequest;
import com.example.mockbit.community.application.response.PostAppResponse;
import com.example.mockbit.community.application.response.PostPageAppResponse;
import com.example.mockbit.community.domain.Post;
import com.example.mockbit.community.domain.PostImage;
import com.example.mockbit.community.domain.Repost;
import com.example.mockbit.community.domain.repository.PostImageRepository;
import com.example.mockbit.community.domain.repository.PostRepository;
import com.example.mockbit.community.domain.repository.RepostRepository;
import com.example.mockbit.user.application.UserReader;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 커뮤니티 글 쓰기·지우기와 목록 조회. 읽기는 누구나, 쓰기와 지우기는 로그인한 사용자만 할 수 있다.
 */
@Service
@Slf4j
public class PostService {

    private final PostRepository postRepository;
    private final PostImageRepository postImageRepository;
    private final RepostRepository repostRepository;
    private final UserReader userReader;
    private final PostAssembler postAssembler;
    private final PostRemover postRemover;
    private final CommunityGuard communityGuard;
    private final Map<PostSort, PostFeedReader> feedReaders = new EnumMap<>(PostSort.class);

    public PostService(
            PostRepository postRepository,
            PostImageRepository postImageRepository,
            RepostRepository repostRepository,
            UserReader userReader,
            PostAssembler postAssembler,
            PostRemover postRemover,
            CommunityGuard communityGuard,
            List<PostFeedReader> feedReaders
    ) {
        this.postRepository = postRepository;
        this.postImageRepository = postImageRepository;
        this.repostRepository = repostRepository;
        this.userReader = userReader;
        this.postAssembler = postAssembler;
        this.postRemover = postRemover;
        this.communityGuard = communityGuard;
        feedReaders.forEach(reader -> this.feedReaders.put(reader.sort(), reader));
    }

    @Transactional
    public PostAppResponse write(Long userId, PostCreateAppRequest request) {
        return save(new Post(userId, request.content()), List.of());
    }

    /**
     * 사진이 붙은 글을 쓴다. 사진 파일은 부르는 쪽이 이미 저장소에 저장해 두었고, 여기서는 글과 함께 DB에 적는다.
     *
     * @param images 붙일 사진. 이 순서대로 보여 준다.
     */
    @Transactional
    public PostAppResponse write(Long userId, String content, List<StoredPostImage> images) {
        return save(new Post(userId, content, !images.isEmpty()), images);
    }

    /**
     * 글을 쓸 수 있는 사용자인지 잠그지 않고 미리 확인한다. 사진을 저장하기 전에 쓴다.
     * 글을 저장할 때는 사용자 행을 잠근 채 다시 확인한다.
     */
    @Transactional(readOnly = true)
    public void requireWritable(Long userId) {
        userReader.getMember(userId);
        communityGuard.requireNotSuspended(userId);
    }

    private PostAppResponse save(Post post, List<StoredPostImage> images) {
        Long userId = post.getAuthorId();
        userReader.getMemberForUpdate(userId);
        communityGuard.requireNotSuspended(userId);
        postRepository.save(post);
        if (!images.isEmpty()) {
            List<PostImage> rows = new ArrayList<>();
            for (int order = 0; order < images.size(); order++) {
                StoredPostImage image = images.get(order);
                rows.add(new PostImage(post.getId(), order, image.fileName(), image.width(), image.height()));
            }
            postImageRepository.saveAll(rows);
        }
        return postAssembler.assemble(post, userId);
    }

    /**
     * 글쓴이만 지울 수 있다. 글에 달린 좋아요, 리포스트, 댓글과 붙인 사진도 함께 지운다.
     */
    @Transactional
    public void delete(Long userId, Long postId) {
        userReader.getMemberForUpdate(userId);
        Post post = postRepository.findByIdForUpdate(postId)
                .orElseThrow(() -> new MockBitException(MockbitErrorCode.POST_NOT_FOUND));
        if (!post.isWrittenBy(userId)) {
            throw new MockBitException(MockbitErrorCode.NOT_POST_AUTHOR);
        }
        postRemover.remove(post);
        log.info("글을 지웠습니다. - User: {}, Post: {}", userId, postId);
    }

    /**
     * 관리자가 신고된 글을 지운다. 이미 없으면 아무 일도 하지 않는다.
     */
    @Transactional
    public void removeByAdmin(Long postId) {
        postRepository.findByIdForUpdate(postId).ifPresent(postRemover::remove);
    }

    @Transactional(readOnly = true)
    public PostAppResponse get(Long viewerId, Long postId) {
        Post post = postRepository.findById(postId)
                .orElseThrow(() -> new MockBitException(MockbitErrorCode.POST_NOT_FOUND));
        return postAssembler.assemble(post, viewerId);
    }

    /**
     * @param viewerId 보는 사람. 로그아웃 상태면 null이고, 그때는 팔로잉 목록을 볼 수 없다.
     */
    @Transactional(readOnly = true)
    public PostPageAppResponse getFeed(Long viewerId, PostFeed feed, PostSort sort, PageQuery query) {
        if (feed == PostFeed.FOLLOWING && viewerId == null) {
            throw new AuthenticationException(MockbitErrorCode.ONLY_FOR_MEMBER);
        }
        PostFeedScope scope = feed == PostFeed.FOLLOWING ? PostFeedScope.followedBy(viewerId) : PostFeedScope.everyone();
        return read(sort, scope, query, viewerId);
    }

    /**
     * 한 사용자가 쓴 글. 최신순이다.
     */
    @Transactional(readOnly = true)
    public PostPageAppResponse getPostsWrittenBy(Long viewerId, Long authorId, PageQuery query) {
        userReader.getUser(authorId);
        return read(PostSort.LATEST, PostFeedScope.writtenBy(authorId), query, viewerId);
    }

    /**
     * 한 사용자가 리포스트한 글. 최근에 리포스트한 순서다.
     */
    @Transactional(readOnly = true)
    public PostPageAppResponse getPostsRepostedBy(Long viewerId, Long userId, PageQuery query) {
        userReader.getUser(userId);
        CursorPage<Repost> reposts = CursorPage.of(
                repostRepository.findLatestByUser(userId, query.beforeId(), query.limitWithLookahead()),
                query.size(),
                Repost::getId);

        List<Long> postIds = reposts.items().stream().map(Repost::getPostId).toList();
        Map<Long, Post> posts = postRepository.findAllById(postIds).stream()
                .collect(Collectors.toMap(Post::getId, Function.identity()));
        List<Post> ordered = postIds.stream().map(posts::get).filter(Objects::nonNull).toList();
        return new PostPageAppResponse(postAssembler.assemble(ordered, viewerId), reposts.nextCursor());
    }

    private PostPageAppResponse read(PostSort sort, PostFeedScope scope, PageQuery query, Long viewerId) {
        PostFeedReader reader = feedReaders.get(sort);
        if (reader == null) {
            throw new MockBitException(MockbitErrorCode.INVALID_FEED_CONDITION);
        }
        CursorPage<Post> page = reader.read(scope, query);
        return new PostPageAppResponse(postAssembler.assemble(page.items(), viewerId), page.nextCursor());
    }
}
