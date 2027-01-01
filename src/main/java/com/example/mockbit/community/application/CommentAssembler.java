package com.example.mockbit.community.application;

import com.example.mockbit.community.application.response.CommentAppResponse;
import com.example.mockbit.community.application.response.PostAuthorAppResponse;
import com.example.mockbit.community.domain.Comment;
import com.example.mockbit.community.domain.repository.CommentLikeRepository;
import com.example.mockbit.community.domain.repository.CommentRepository;
import com.example.mockbit.user.application.UserReader;
import com.example.mockbit.user.domain.User;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 댓글에 글쓴이 정보, 좋아요 수와 답글 수, 보는 사람 기준의 표시(좋아요 여부, 내 댓글인지)를 붙여 응답으로 만든다.
 * 댓글이 여러 개여도 종류별로 한 번씩만 읽는다.
 */
@Component
@RequiredArgsConstructor
public class CommentAssembler {

    private final UserReader userReader;
    private final CommentRepository commentRepository;
    private final CommentLikeRepository commentLikeRepository;

    /**
     * @param viewerId 보는 사람. 로그아웃 상태면 null
     */
    public List<CommentAppResponse> assemble(List<Comment> comments, Long viewerId) {
        if (comments.isEmpty()) {
            return List.of();
        }
        List<Long> commentIds = comments.stream().map(Comment::getId).toList();
        Set<Long> authorIds = comments.stream().map(Comment::getAuthorId).collect(Collectors.toSet());
        Map<Long, User> authors = userReader.findAllByIds(authorIds);
        Map<Long, Long> likeCounts = toCounts(commentLikeRepository.countByCommentIds(commentIds));
        Map<Long, Long> replyCounts = toCounts(commentRepository.countRepliesByParentIds(commentIds));
        Set<Long> liked = viewerId == null
                ? Set.of() : new HashSet<>(commentLikeRepository.findLikedCommentIds(viewerId, commentIds));

        return comments.stream()
                .map(comment -> CommentAppResponse.of(
                        comment,
                        authorOf(comment, authors),
                        likeCounts.getOrDefault(comment.getId(), 0L),
                        liked.contains(comment.getId()),
                        replyCounts.getOrDefault(comment.getId(), 0L),
                        comment.isWrittenBy(viewerId)))
                .toList();
    }

    public CommentAppResponse assemble(Comment comment, Long viewerId) {
        return assemble(List.of(comment), viewerId).get(0);
    }

    /**
     * [번호, 개수] 줄들을 번호 → 개수로 바꾼다.
     */
    static Map<Long, Long> toCounts(List<Object[]> rows) {
        Map<Long, Long> counts = new HashMap<>();
        for (Object[] row : rows) {
            counts.put(((Number) row[0]).longValue(), ((Number) row[1]).longValue());
        }
        return counts;
    }

    private PostAuthorAppResponse authorOf(Comment comment, Map<Long, User> authors) {
        User author = authors.get(comment.getAuthorId());
        return author == null ? PostAuthorAppResponse.unknown(comment.getAuthorId()) : PostAuthorAppResponse.of(author);
    }
}
