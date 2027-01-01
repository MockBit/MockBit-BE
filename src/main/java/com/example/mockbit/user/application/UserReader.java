package com.example.mockbit.user.application;

import com.example.mockbit.common.auth.application.AdminChecker;
import com.example.mockbit.common.exception.AuthenticationException;
import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.user.domain.User;
import com.example.mockbit.user.domain.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 다른 기능에서 사용자를 읽을 때 쓰는 창구.
 */
@Component
@RequiredArgsConstructor
public class UserReader implements AdminChecker {

    private final UserRepository userRepository;

    /**
     * 로그인한 본인을 사용자 행을 잠근 채 읽는다. 글쓰기·좋아요·팔로우처럼 본인이 무언가를 남기는 동작이 쓴다.
     * 탈퇴도 같은 행을 잠그므로, 탈퇴와 겹쳐 주인 없는 데이터가 남지 않는다.
     * 토큰은 남아 있지만 이미 탈퇴한 사용자면 로그인이 필요하다고 답한다.
     */
    public User getMemberForUpdate(Long userId) {
        if (userId == null) {
            throw new AuthenticationException(MockbitErrorCode.ONLY_FOR_MEMBER);
        }
        return userRepository.findByIdForUpdate(userId)
                .orElseThrow(() -> new AuthenticationException(MockbitErrorCode.ONLY_FOR_MEMBER));
    }

    /**
     * 로그인한 본인을 잠그지 않고 읽는다. 토큰은 남아 있지만 이미 탈퇴한 사용자면 로그인이 필요하다고 답한다.
     */
    public User getMember(Long userId) {
        if (userId == null) {
            throw new AuthenticationException(MockbitErrorCode.ONLY_FOR_MEMBER);
        }
        return userRepository.findById(userId)
                .orElseThrow(() -> new AuthenticationException(MockbitErrorCode.ONLY_FOR_MEMBER));
    }

    @Override
    public boolean isAdmin(Long userId) {
        return userId != null && userRepository.findById(userId).map(User::isAdmin).orElse(false);
    }

    public User getUser(Long userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new MockBitException(MockbitErrorCode.USER_NOT_FOUND));
    }

    public User getUserForUpdate(Long userId) {
        return userRepository.findByIdForUpdate(userId)
                .orElseThrow(() -> new MockBitException(MockbitErrorCode.USER_NOT_FOUND));
    }

    public boolean exists(Long userId) {
        return userId != null && userRepository.existsById(userId);
    }

    public Map<Long, User> findAllByIds(Collection<Long> userIds) {
        if (userIds.isEmpty()) {
            return Map.of();
        }
        return userRepository.findAllById(userIds).stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));
    }
}
