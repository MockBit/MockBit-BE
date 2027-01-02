package com.example.mockbit.community;

import com.example.mockbit.community.domain.Comment;
import com.example.mockbit.community.domain.Follow;
import com.example.mockbit.community.domain.Post;
import com.example.mockbit.community.domain.PostImage;
import com.example.mockbit.community.domain.Report;
import com.example.mockbit.community.domain.ReportReason;
import com.example.mockbit.community.domain.Repost;
import com.example.mockbit.community.domain.Suspension;
import com.example.mockbit.user.domain.User;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;

/**
 * 커뮤니티 테스트에 쓰는, 번호가 붙은 객체를 만든다.
 */
final class CommunityFixtures {

    static final Instant WRITTEN_AT = Instant.parse("2026-12-31T03:00:00Z");

    private CommunityFixtures() {
    }

    static User user(long id, String nickname) {
        User user = User.createUser("user%04d".formatted(id), "Password1!", nickname);
        ReflectionTestUtils.setField(user, "id", id);
        return user;
    }

    static User admin(long id, String nickname) {
        User admin = user(id, nickname);
        admin.grantAdmin();
        return admin;
    }

    static Post post(long id, long authorId, String content) {
        Post post = new Post(authorId, content);
        ReflectionTestUtils.setField(post, "id", id);
        ReflectionTestUtils.setField(post, "createdAt", WRITTEN_AT);
        return post;
    }

    /** 사진만 있는 글 */
    static Post imageOnlyPost(long id, long authorId) {
        Post post = new Post(authorId, "", true);
        ReflectionTestUtils.setField(post, "id", id);
        ReflectionTestUtils.setField(post, "createdAt", WRITTEN_AT);
        return post;
    }

    static PostImage postImage(long postId, int sortOrder, String fileName, int width, int height) {
        return new PostImage(postId, sortOrder, fileName, width, height);
    }

    /**
     * @param parentId 답글이면 부모 댓글의 번호, 글에 바로 단 댓글이면 null
     */
    static Comment comment(long id, long postId, long authorId, Long parentId, String content) {
        Comment comment = new Comment(postId, authorId, parentId, content);
        ReflectionTestUtils.setField(comment, "id", id);
        ReflectionTestUtils.setField(comment, "createdAt", WRITTEN_AT);
        return comment;
    }

    static Repost repost(long id, long postId, long userId) {
        Repost repost = new Repost(postId, userId);
        ReflectionTestUtils.setField(repost, "id", id);
        return repost;
    }

    static Follow follow(long id, long followerId, long followeeId) {
        Follow follow = new Follow(followerId, followeeId);
        ReflectionTestUtils.setField(follow, "id", id);
        return follow;
    }

    static Report postReport(long id, long reporterId, Post post) {
        return numbered(id, Report.ofPost(reporterId, post, ReportReason.SPAM, null));
    }

    static Report commentReport(long id, long reporterId, Comment comment) {
        return numbered(id, Report.ofComment(reporterId, comment, ReportReason.ABUSE, null));
    }

    static Report userReport(long id, long reporterId, long targetUserId) {
        return numbered(id, Report.ofUser(reporterId, targetUserId, ReportReason.FRAUD, null));
    }

    static Suspension temporarySuspension(long id, long userId, int days, Instant startsAt) {
        Suspension suspension = Suspension.temporary(userId, days, "도배", null, 99L, startsAt);
        ReflectionTestUtils.setField(suspension, "id", id);
        return suspension;
    }

    static Suspension permanentSuspension(long id, long userId, Instant startsAt) {
        Suspension suspension = Suspension.permanent(userId, "사기", null, 99L, startsAt);
        ReflectionTestUtils.setField(suspension, "id", id);
        return suspension;
    }

    private static Report numbered(long id, Report report) {
        ReflectionTestUtils.setField(report, "id", id);
        ReflectionTestUtils.setField(report, "createdAt", WRITTEN_AT);
        return report;
    }
}
