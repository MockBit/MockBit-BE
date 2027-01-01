package com.example.mockbit.community.application;

import com.example.mockbit.common.exception.ForbiddenException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.community.domain.Suspension;
import com.example.mockbit.community.domain.repository.SuspensionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Optional;

/**
 * 커뮤니티에 무언가를 남기기 전에 이용 정지 상태인지 확인한다.
 * 글·댓글 쓰기, 좋아요, 리포스트, 팔로우가 이 확인을 거친다. 읽기와 지우기·취소는 거치지 않는다.
 */
@Component
@RequiredArgsConstructor
public class CommunityGuard {

    private static final DateTimeFormatter UNTIL_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final SuspensionRepository suspensionRepository;
    private final Clock clock;

    public void requireNotSuspended(Long userId) {
        currentSuspension(userId).ifPresent(suspension -> {
            throw new ForbiddenException(MockbitErrorCode.COMMUNITY_SUSPENDED, messageOf(suspension));
        });
    }

    /**
     * 지금 효력이 있는 정지. 여러 개면 영구 정지를, 없으면 가장 늦게 끝나는 것을 고른다.
     */
    public Optional<Suspension> currentSuspension(Long userId) {
        return strongest(suspensionRepository.findActiveByUserId(userId, clock.instant()));
    }

    static Optional<Suspension> strongest(List<Suspension> active) {
        return active.stream().reduce((a, b) -> {
            if (a.isPermanent()) {
                return a;
            }
            if (b.isPermanent()) {
                return b;
            }
            return a.getEndsAt().isBefore(b.getEndsAt()) ? b : a;
        });
    }

    private String messageOf(Suspension suspension) {
        if (suspension.isPermanent()) {
            return "커뮤니티 이용이 영구 정지되었습니다.";
        }
        String until = UNTIL_FORMAT.format(suspension.getEndsAt().atZone(clock.getZone()));
        return "커뮤니티 이용이 정지되었습니다. (" + until + "까지)";
    }
}
