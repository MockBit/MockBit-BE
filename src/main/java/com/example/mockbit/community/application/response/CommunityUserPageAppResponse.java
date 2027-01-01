package com.example.mockbit.community.application.response;

import java.util.List;

/**
 * @param nextCursor 다음 쪽을 읽을 때 cursor로 보낼 값. 마지막 쪽이면 null
 */
public record CommunityUserPageAppResponse(
        List<CommunityUserAppResponse> users,
        String nextCursor
) {
}
