package com.example.mockbit.community.application;

import com.example.mockbit.common.exception.AuthenticationException;
import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.community.application.response.CommunityUserAppResponse;
import com.example.mockbit.community.application.response.CommunityUserPageAppResponse;
import com.example.mockbit.community.application.response.FollowAppResponse;
import com.example.mockbit.community.domain.Follow;
import com.example.mockbit.community.domain.repository.FollowRepository;
import com.example.mockbit.user.application.UserReader;
import com.example.mockbit.user.domain.User;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * 팔로우와 팔로워·팔로잉 목록. 팔로우와 취소는 로그인한 사용자만 할 수 있고, 목록은 누구나 볼 수 있다.
 */
@Service
@RequiredArgsConstructor
public class FollowService {

    private final FollowRepository followRepository;
    private final UserReader userReader;
    private final CommunityGuard communityGuard;

    /**
     * 이미 팔로우하고 있으면 그대로 둔다.
     * 두 사용자 행을 번호가 작은 쪽부터 잠근다. 서로를 동시에 팔로우해도 엇갈려 멈추지 않고, 상대가 탈퇴하는 중이어도 주인 없는 팔로우가 남지 않는다.
     */
    @Transactional
    public FollowAppResponse follow(Long followerId, Long followeeId) {
        if (followerId == null) {
            throw new AuthenticationException(MockbitErrorCode.ONLY_FOR_MEMBER);
        }
        if (followerId.equals(followeeId)) {
            throw new MockBitException(MockbitErrorCode.CANNOT_FOLLOW_SELF);
        }
        if (followerId < followeeId) {
            userReader.getMemberForUpdate(followerId);
            userReader.getUserForUpdate(followeeId);
        } else {
            userReader.getUserForUpdate(followeeId);
            userReader.getMemberForUpdate(followerId);
        }
        communityGuard.requireNotSuspended(followerId);

        if (!followRepository.existsByFollowerIdAndFolloweeId(followerId, followeeId)) {
            followRepository.save(new Follow(followerId, followeeId));
        }
        return new FollowAppResponse(true, followRepository.countByFolloweeId(followeeId));
    }

    /**
     * 팔로우하고 있지 않았어도 성공으로 답한다.
     */
    @Transactional
    public FollowAppResponse unfollow(Long followerId, Long followeeId) {
        userReader.getMemberForUpdate(followerId);
        userReader.getUser(followeeId);
        followRepository.deleteByFollowerIdAndFolloweeId(followerId, followeeId);
        return new FollowAppResponse(false, followRepository.countByFolloweeId(followeeId));
    }

    /**
     * 이 사용자를 팔로우하는 사람들.
     */
    @Transactional(readOnly = true)
    public CommunityUserPageAppResponse getFollowers(Long viewerId, Long userId, PageQuery query) {
        userReader.getUser(userId);
        List<Follow> rows = followRepository.findFollowersOf(userId, query.beforeId(), query.limitWithLookahead());
        return toUsers(CursorPage.of(rows, query.size(), Follow::getId), Follow::getFollowerId, viewerId);
    }

    /**
     * 이 사용자가 팔로우하는 사람들.
     */
    @Transactional(readOnly = true)
    public CommunityUserPageAppResponse getFollowings(Long viewerId, Long userId, PageQuery query) {
        userReader.getUser(userId);
        List<Follow> rows = followRepository.findFollowingsOf(userId, query.beforeId(), query.limitWithLookahead());
        return toUsers(CursorPage.of(rows, query.size(), Follow::getId), Follow::getFolloweeId, viewerId);
    }

    private CommunityUserPageAppResponse toUsers(CursorPage<Follow> page, Function<Follow, Long> userIdOf, Long viewerId) {
        List<Long> userIds = page.items().stream().map(userIdOf).toList();
        Map<Long, User> users = userReader.findAllByIds(userIds);
        Set<Long> followedByViewer = viewerId == null || userIds.isEmpty()
                ? Set.of() : new HashSet<>(followRepository.findFolloweeIdsAmong(viewerId, userIds));

        List<CommunityUserAppResponse> responses = userIds.stream()
                .filter(users::containsKey)
                .map(userId -> CommunityUserAppResponse.of(
                        users.get(userId), followedByViewer.contains(userId), userId.equals(viewerId)))
                .toList();
        return new CommunityUserPageAppResponse(responses, page.nextCursor());
    }
}
