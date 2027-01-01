package com.example.mockbit.community.application;

import com.example.mockbit.community.application.response.CommunityProfileAppResponse;
import com.example.mockbit.community.domain.repository.FollowRepository;
import com.example.mockbit.community.domain.repository.PostRepository;
import com.example.mockbit.user.application.UserReader;
import com.example.mockbit.user.domain.User;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 커뮤니티에서 보이는 사용자 프로필. 누구나 볼 수 있다.
 */
@Service
@RequiredArgsConstructor
public class CommunityProfileService {

    private final UserReader userReader;
    private final PostRepository postRepository;
    private final FollowRepository followRepository;

    /**
     * @param viewerId 보는 사람. 로그아웃 상태면 null
     */
    @Transactional(readOnly = true)
    public CommunityProfileAppResponse getProfile(Long viewerId, Long userId) {
        User user = userReader.getUser(userId);
        boolean me = userId.equals(viewerId);
        boolean following = viewerId != null && !me
                && followRepository.existsByFollowerIdAndFolloweeId(viewerId, userId);
        return CommunityProfileAppResponse.of(
                user,
                postRepository.countByAuthorId(userId),
                followRepository.countByFolloweeId(userId),
                followRepository.countByFollowerId(userId),
                following,
                me
        );
    }
}
