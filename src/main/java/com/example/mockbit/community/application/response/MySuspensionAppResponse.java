package com.example.mockbit.community.application.response;

import com.example.mockbit.community.domain.Suspension;

/**
 * 로그인한 사용자 본인의 커뮤니티 이용 정지 상태.
 *
 * @param until 정지가 끝나는 시각(ISO-8601, UTC). 정지가 아니거나 영구 정지면 null
 */
public record MySuspensionAppResponse(
        boolean suspended,
        boolean permanent,
        String until,
        String reason
) {
    public static MySuspensionAppResponse none() {
        return new MySuspensionAppResponse(false, false, null, null);
    }

    public static MySuspensionAppResponse of(Suspension suspension) {
        return new MySuspensionAppResponse(
                true,
                suspension.isPermanent(),
                suspension.getEndsAt() == null ? null : suspension.getEndsAt().toString(),
                suspension.getReason());
    }
}
