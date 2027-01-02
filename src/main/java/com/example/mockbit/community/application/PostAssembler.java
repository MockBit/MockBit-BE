package com.example.mockbit.community.application;

import com.example.mockbit.community.application.response.PostAppResponse;
import com.example.mockbit.community.application.response.PostAuthorAppResponse;
import com.example.mockbit.community.application.response.PostImageAppResponse;
import com.example.mockbit.community.domain.Post;
import com.example.mockbit.community.domain.repository.CommentRepository;
import com.example.mockbit.community.domain.repository.PostImageRepository;
import com.example.mockbit.community.domain.repository.PostLikeRepository;
import com.example.mockbit.community.domain.repository.RepostRepository;
import com.example.mockbit.user.application.UserReader;
import com.example.mockbit.user.domain.User;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 글에 글쓴이 정보, 붙인 사진, 댓글 수와 보는 사람 기준의 표시(좋아요·리포스트 여부, 내 글인지)를 붙여 응답으로 만든다.
 * 글이 여러 개여도 글쓴이·사진·댓글 수·좋아요·리포스트를 한 번씩만 읽는다.
 */
@Component
@RequiredArgsConstructor
public class PostAssembler {

    private final UserReader userReader;
    private final PostLikeRepository postLikeRepository;
    private final RepostRepository repostRepository;
    private final CommentRepository commentRepository;
    private final PostImageRepository postImageRepository;

    /**
     * @param viewerId 보는 사람. 로그아웃 상태면 null
     */
    public List<PostAppResponse> assemble(List<Post> posts, Long viewerId) {
        if (posts.isEmpty()) {
            return List.of();
        }
        List<Long> postIds = posts.stream().map(Post::getId).toList();
        Set<Long> authorIds = posts.stream().map(Post::getAuthorId).collect(Collectors.toSet());
        Map<Long, User> authors = userReader.findAllByIds(authorIds);
        Map<Long, Long> commentCounts = CommentAssembler.toCounts(commentRepository.countByPostIds(postIds));
        Map<Long, List<PostImageAppResponse>> images = PostImageAppResponse.byPost(postImageRepository.findByPostIds(postIds));
        Set<Long> liked = viewerId == null
                ? Set.of() : new HashSet<>(postLikeRepository.findLikedPostIds(viewerId, postIds));
        Set<Long> reposted = viewerId == null
                ? Set.of() : new HashSet<>(repostRepository.findRepostedPostIds(viewerId, postIds));

        return posts.stream()
                .map(post -> PostAppResponse.of(
                        post,
                        authorOf(post, authors),
                        images.getOrDefault(post.getId(), List.of()),
                        commentCounts.getOrDefault(post.getId(), 0L),
                        liked.contains(post.getId()),
                        reposted.contains(post.getId()),
                        post.isWrittenBy(viewerId)))
                .toList();
    }

    public PostAppResponse assemble(Post post, Long viewerId) {
        return assemble(List.of(post), viewerId).get(0);
    }

    private PostAuthorAppResponse authorOf(Post post, Map<Long, User> authors) {
        User author = authors.get(post.getAuthorId());
        return author == null ? PostAuthorAppResponse.unknown(post.getAuthorId()) : PostAuthorAppResponse.of(author);
    }
}
