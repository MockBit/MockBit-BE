package com.example.mockbit.community.application;

import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.community.application.response.LikeAppResponse;
import com.example.mockbit.community.application.response.RepostAppResponse;
import com.example.mockbit.community.domain.Post;
import com.example.mockbit.community.domain.PostLike;
import com.example.mockbit.community.domain.Repost;
import com.example.mockbit.community.domain.repository.PostLikeRepository;
import com.example.mockbit.community.domain.repository.PostRepository;
import com.example.mockbit.community.domain.repository.RepostRepository;
import com.example.mockbit.user.application.UserReader;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 좋아요와 리포스트. 로그인한 사용자만 할 수 있다.
 * <p>
 * 같은 요청을 여러 번 보내도 결과가 같다. 이미 누른 좋아요를 또 누르면 그대로이고, 누르지 않은 좋아요를 취소해도 그대로다.
 * 사용자 행 다음에 글 행을 잠그고 나서 기록과 글의 수를 함께 바꾸므로, 여러 사람이 동시에 눌러도 수가 어긋나지 않는다.
 */
@Service
@RequiredArgsConstructor
public class PostReactionService {

    private final PostRepository postRepository;
    private final PostLikeRepository postLikeRepository;
    private final RepostRepository repostRepository;
    private final UserReader userReader;
    private final CommunityGuard communityGuard;
    private final EntityManager entityManager;

    @Transactional
    public LikeAppResponse like(Long userId, Long postId) {
        Post post = lock(userId, postId);
        communityGuard.requireNotSuspended(userId);
        if (!postLikeRepository.existsByPostIdAndUserId(postId, userId)) {
            postLikeRepository.save(new PostLike(postId, userId));
            post.increaseLikeCount();
        }
        return new LikeAppResponse(true, post.getLikeCount());
    }

    @Transactional
    public LikeAppResponse unlike(Long userId, Long postId) {
        Post post = lock(userId, postId);
        if (postLikeRepository.deleteByPostIdAndUserId(postId, userId) > 0) {
            post.decreaseLikeCount();
        }
        return new LikeAppResponse(false, post.getLikeCount());
    }

    @Transactional
    public RepostAppResponse repost(Long userId, Long postId) {
        Post post = lock(userId, postId);
        communityGuard.requireNotSuspended(userId);
        if (!repostRepository.existsByPostIdAndUserId(postId, userId)) {
            repostRepository.save(new Repost(postId, userId));
            post.increaseRepostCount();
        }
        return new RepostAppResponse(true, post.getRepostCount());
    }

    @Transactional
    public RepostAppResponse undoRepost(Long userId, Long postId) {
        Post post = lock(userId, postId);
        if (repostRepository.deleteByPostIdAndUserId(postId, userId) > 0) {
            post.decreaseRepostCount();
        }
        return new RepostAppResponse(false, post.getRepostCount());
    }

    /**
     * 글 행을 잠그고 최신 값을 돌려준다.
     * 같은 요청에서 잠그기 전에 읽어 둔 값이 남아 있을 수 있으므로 잠근 뒤 다시 읽는다.
     */
    private Post lock(Long userId, Long postId) {
        userReader.getMemberForUpdate(userId);
        Post post = postRepository.findByIdForUpdate(postId)
                .orElseThrow(() -> new MockBitException(MockbitErrorCode.POST_NOT_FOUND));
        entityManager.refresh(post, LockModeType.PESSIMISTIC_WRITE);
        return post;
    }
}
