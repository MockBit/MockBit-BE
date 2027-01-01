package com.example.mockbit.community.application.response;

import com.example.mockbit.community.domain.Suspension;

import java.time.Instant;

/**
 * 관리자 화면에 보이는 정지 기록.
 *
 * @param user      정지된 사용자. 탈퇴했으면 null
 * @param endsAt    정지가 끝나는 시각. 영구 정지면 null
 * @param active    지금 효력이 있는지
 * @param createdBy 정지한 관리자. 탈퇴했으면 null
 */
public record SuspensionAppResponse(
        Long id,
        PostAuthorAppResponse user,
        String type,
        String reason,
        String startsAt,
        String endsAt,
        boolean active,
        Long reportId,
        PostAuthorAppResponse createdBy,
        String liftedAt
) {
    public static SuspensionAppResponse of(
            Suspension suspension, PostAuthorAppResponse user, PostAuthorAppResponse createdBy, Instant now
    ) {
        return new SuspensionAppResponse(
                suspension.getId(),
                user,
                suspension.getType().name(),
                suspension.getReason(),
                suspension.getStartsAt().toString(),
                suspension.getEndsAt() == null ? null : suspension.getEndsAt().toString(),
                suspension.isActiveAt(now),
                suspension.getReportId(),
                createdBy,
                suspension.getLiftedAt() == null ? null : suspension.getLiftedAt().toString());
    }
}
