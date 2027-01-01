package com.example.mockbit.community.application;

import com.example.mockbit.community.domain.Post;
import com.example.mockbit.community.domain.repository.CommentLikeRepository;
import com.example.mockbit.community.domain.repository.CommentRepository;
import com.example.mockbit.community.domain.repository.PostLikeRepository;
import com.example.mockbit.community.domain.repository.PostRepository;
import com.example.mockbit.community.domain.repository.RepostRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 글 하나를 거기에 달린 것들(좋아요, 리포스트, 댓글, 댓글 좋아요)과 함께 지운다.
 * 글쓴이가 지울 때와 관리자가 지울 때 함께 쓴다. 부르는 쪽이 먼저 글 행을 잠가 두어야 한다.
 */
@Component
@RequiredArgsConstructor
public class PostRemover {

    private final PostRepository postRepository;
    private final PostLikeRepository postLikeRepository;
    private final RepostRepository repostRepository;
    private final CommentRepository commentRepository;
    private final CommentLikeRepository commentLikeRepository;

    public void remove(Post post) {
        Long postId = post.getId();
        commentLikeRepository.deleteByPostId(postId);
        commentRepository.deleteByPostId(postId);
        postLikeRepository.deleteByPostId(postId);
        repostRepository.deleteByPostId(postId);
        postRepository.delete(post);
    }
}
