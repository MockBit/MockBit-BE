package com.example.mockbit.community.application;

import com.example.mockbit.common.support.AfterCommit;
import com.example.mockbit.community.domain.repository.CommentLikeRepository;
import com.example.mockbit.community.domain.repository.CommentRepository;
import com.example.mockbit.community.domain.repository.FollowRepository;
import com.example.mockbit.community.domain.repository.PostImageRepository;
import com.example.mockbit.community.domain.repository.PostLikeRepository;
import com.example.mockbit.community.domain.repository.PostRepository;
import com.example.mockbit.community.domain.repository.ReportRepository;
import com.example.mockbit.community.domain.repository.RepostRepository;
import com.example.mockbit.community.domain.repository.SuspensionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.TreeSet;

/**
 * 회원 탈퇴 때 한 사용자의 커뮤니티 활동(글과 붙인 사진, 댓글, 좋아요, 리포스트, 팔로우)과 신고·정지 기록을 모두 지운다.
 * 부르는 쪽이 먼저 사용자 행을 잠가 두어야 한다.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class CommunityDataRemover {

    private final PostRepository postRepository;
    private final PostLikeRepository postLikeRepository;
    private final RepostRepository repostRepository;
    private final CommentRepository commentRepository;
    private final CommentLikeRepository commentLikeRepository;
    private final FollowRepository followRepository;
    private final ReportRepository reportRepository;
    private final SuspensionRepository suspensionRepository;
    private final PostImageRepository postImageRepository;
    private final PostImageStorage postImageStorage;

    @Transactional
    public void removeAllOf(Long userId) {
        lockPostsInvolving(userId);

        // 이 사용자가 남의 댓글에 남긴 좋아요
        commentLikeRepository.deleteByUserId(userId);

        // 이 사용자가 쓴 댓글과 거기에 달린 답글, 그 좋아요
        List<Long> commentIds = commentRepository.findIdsByAuthorId(userId);
        if (!commentIds.isEmpty()) {
            commentLikeRepository.deleteOfRepliesOf(commentIds);
            commentLikeRepository.deleteByCommentIds(commentIds);
            commentRepository.deleteRepliesOf(commentIds);
            commentRepository.deleteByAuthorId(userId);
        }

        // 이 사용자가 남의 글에 남긴 좋아요·리포스트: 그 글들의 수를 먼저 줄이고 기록을 지운다.
        postRepository.decreaseLikeCountsOfPostsLikedBy(userId);
        postLikeRepository.deleteByUserId(userId);
        postRepository.decreaseRepostCountsOfPostsRepostedBy(userId);
        repostRepository.deleteByUserId(userId);

        // 이 사용자가 쓴 글과 거기에 달린 댓글·좋아요·리포스트·사진
        commentLikeRepository.deleteByPostAuthorId(userId);
        commentRepository.deleteByPostAuthorId(userId);
        postLikeRepository.deleteByPostAuthorId(userId);
        repostRepository.deleteByPostAuthorId(userId);
        List<String> imageFiles = postImageRepository.findFileNamesByPostAuthorId(userId);
        if (!imageFiles.isEmpty()) {
            postImageRepository.deleteByPostAuthorId(userId);
            // 파일은 탈퇴가 확정된 뒤에 지운다.
            AfterCommit.run(() -> postImageStorage.deleteAll(imageFiles));
        }
        int posts = postRepository.deleteByAuthorId(userId);

        int follows = followRepository.deleteAllInvolving(userId);
        reportRepository.deleteAllInvolving(userId);
        suspensionRepository.deleteByUserId(userId);
        log.info("탈퇴하는 사용자의 커뮤니티 활동을 지웠습니다. - User: {}, 글: {}건, 댓글: {}건, 팔로우: {}건",
                userId, posts, commentIds.size(), follows);
    }

    /**
     * 이 사용자의 글과, 이 사용자의 댓글이 달린 글의 행을 번호가 작은 것부터 잠근다.
     * 지우는 동안 다른 사람이 그 글에 좋아요·댓글·답글을 남겨 주인 없는 데이터가 생기는 일을 막는다.
     */
    private void lockPostsInvolving(Long userId) {
        TreeSet<Long> postIds = new TreeSet<>(postRepository.findIdsByAuthorId(userId));
        postIds.addAll(commentRepository.findPostIdsByAuthorId(userId));
        if (!postIds.isEmpty()) {
            postRepository.findAllByIdForUpdate(postIds);
        }
    }
}
